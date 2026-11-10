package com.example.engine

import android.content.Context
import android.util.Log
import com.example.data.local.entity.ChatMessageEntity
import com.example.data.model.AssistantStatus
import com.example.data.model.AssistantVisualState
import com.example.data.model.PendingConfirmationAction
import com.example.data.repository.ChatRepository
import com.example.data.repository.MemoryRepository
import com.example.data.repository.NexorPreferencesRepository
import com.example.data.repository.NexorSettings
import com.example.data.repository.NotificationRepository
import com.example.data.repository.VoiceAuthRepository
import com.example.engine.ai.GeminiAiEngine
import com.example.engine.ai.LocalIntentFallbackEngine
import com.example.engine.control.PhoneControlEngine
import com.example.engine.control.WhatsAppController
import com.example.engine.control.WhatsAppMessageDraft
import com.example.engine.voice.AudioFeatures
import com.example.engine.voice.SpeakerVerifier
import com.example.engine.voice.SpeechRecognitionManager
import com.example.engine.voice.TextToSpeechManager
import com.example.engine.voice.WakeWordDetector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class NexorOrchestrator(
    private val context: Context,
    private val scope: CoroutineScope,
    private val preferencesRepository: NexorPreferencesRepository,
    private val memoryRepository: MemoryRepository,
    private val noteRepository: com.example.data.repository.NoteRepository,
    private val chatRepository: ChatRepository,
    private val notificationRepository: NotificationRepository,
    private val voiceAuthRepository: VoiceAuthRepository,
    val liteRtLmEngine: com.example.engine.ai.LiteRtLmEngine? = null
) {
    private val TAG = "NexorOrchestrator"

    val phoneControl = PhoneControlEngine(context)
    val whatsAppController = WhatsAppController(context, notificationRepository)
    private val speakerVerifier = SpeakerVerifier()
    val multiProviderAiEngine = com.example.engine.ai.MultiProviderAiEngine(liteRtLmEngine)
    private val localIntentEngine = LocalIntentFallbackEngine(phoneControl, whatsAppController, noteRepository)

    private val _assistantStatus = MutableStateFlow(AssistantStatus())
    val assistantStatus: StateFlow<AssistantStatus> = _assistantStatus.asStateFlow()

    private val _audioWaveRms = MutableStateFlow(0f)
    val audioWaveRms: StateFlow<Float> = _audioWaveRms.asStateFlow()

    private var speechRecognizer: SpeechRecognitionManager? = null
    var ttsManager: TextToSpeechManager? = null
        private set
    private var wakeWordDetector: WakeWordDetector? = null
    private var isInitialized = false

    private var pendingAction: PendingConfirmationAction? = null

    fun setPendingAction(action: PendingConfirmationAction?) {
        pendingAction = action
        _assistantStatus.value = _assistantStatus.value.copy(pendingAction = action)
    }

    fun initialize() {
        if (isInitialized) return
        isInitialized = true

        ttsManager = TextToSpeechManager(
            context = context,
            onInitSuccess = {
                Log.d(TAG, "TTS initialized successfully")
            },
            onInitError = { err ->
                Log.e(TAG, "TTS initialization error: $err")
            }
        )

        speechRecognizer = SpeechRecognitionManager(
            context = context,
            scope = scope,
            onReadyForSpeech = {
                _assistantStatus.value = _assistantStatus.value.copy(
                    visualState = AssistantVisualState.LISTENING,
                    isMicActive = true,
                    statusMessage = "Listening to you…"
                )
            },
            onRmsChanged = { rms ->
                _audioWaveRms.value = rms.coerceAtLeast(0f)
            },
            onPartialResult = { partial ->
                _assistantStatus.value = _assistantStatus.value.copy(
                    lastRecognizedText = partial
                )
            },
            onFinalResult = { text ->
                _audioWaveRms.value = 0f
                handleRecognizedSpeech(text)
            },
            onError = { code, errorMsg ->
                _audioWaveRms.value = 0f
                if (_assistantStatus.value.visualState == AssistantVisualState.LISTENING) {
                    _assistantStatus.value = _assistantStatus.value.copy(
                        visualState = AssistantVisualState.IDLE,
                        isMicActive = false,
                        statusMessage = "Ready • Say \"Hey NEXOR\" or tap mic"
                    )
                }
                resumeWakeWordListening()
            }
        )

        wakeWordDetector = WakeWordDetector(
            speakerVerifier = speakerVerifier,
            onWakeWordDetected = { phrase, features ->
                handleWakeWordTrigger(phrase, features)
            },
            onAudioLevelUpdate = { level ->
                if (_assistantStatus.value.visualState == AssistantVisualState.IDLE) {
                    _audioWaveRms.value = (level / 100f).coerceIn(0f, 10f)
                }
            }
        )

        // Observe settings changes
        scope.launch {
            preferencesRepository.settingsFlow.collect { settings ->
                wakeWordDetector?.setMuted(settings.emergencyMicMute)
                if (settings.emergencyMicMute) {
                    stopAllAudioProcessing()
                } else if (settings.wakeWordEnabled && !settings.emergencyMicMute) {
                    startWakeWordListening(settings.wakeWordSensitivity)
                } else {
                    wakeWordDetector?.stopListening()
                }
            }
        }

        // Auto-initialize existing Gemma 3 model from private app storage in background
        scope.launch(Dispatchers.IO) {
            val existing = liteRtLmEngine?.findExistingModelFile()
            if (existing != null && liteRtLmEngine?.currentState == com.example.engine.ai.LiteRtLmEngine.State.UNINITIALIZED) {
                Log.d(TAG, "Found existing local model: ${existing.name}, initializing LiteRT-LM in background...")
                liteRtLmEngine.initialize(existing)
            }
        }
    }

    private fun handleWakeWordTrigger(phrase: String, features: AudioFeatures) {
        scope.launch(Dispatchers.Main) {
            val settings = preferencesRepository.settingsFlow.first()
            if (settings.emergencyMicMute) return@launch

            // Check voice authentication
            if (settings.voiceAuthEnabled) {
                val profile = voiceAuthRepository.getProfile()
                val authResult = speakerVerifier.verifySpeaker(features, profile, settings.voiceAuthStrictness)
                _assistantStatus.value = _assistantStatus.value.copy(
                    isSpeakerVerified = authResult.isVerified,
                    lastSpeakerConfidence = authResult.confidence
                )
                if (!authResult.isVerified) {
                    _assistantStatus.value = _assistantStatus.value.copy(
                        visualState = AssistantVisualState.ERROR,
                        statusMessage = "Unauthorized voice detected"
                    )
                    speakAndDisplayResponse("Unauthorized voice detected. Action locked.", "VOICE_AUTH_REJECTED")
                    return@launch
                }
            }

            // Activated by wake phrase
            pauseWakeWordListening()
            ttsManager?.stop()
            _assistantStatus.value = _assistantStatus.value.copy(
                visualState = AssistantVisualState.LISTENING,
                isMicActive = true,
                statusMessage = "Hey! How can I help you?"
            )
            speechRecognizer?.startListening(settings.ttsLanguage)
        }
    }

    fun startManualListening() {
        scope.launch(Dispatchers.Main) {
            val settings = preferencesRepository.settingsFlow.first()
            if (settings.emergencyMicMute) return@launch

            pauseWakeWordListening()
            ttsManager?.stop()
            _assistantStatus.value = _assistantStatus.value.copy(
                visualState = AssistantVisualState.LISTENING,
                isMicActive = true,
                statusMessage = "Listening…"
            )
            speechRecognizer?.startListening(settings.ttsLanguage)
        }
    }

    fun stopManualListening() {
        speechRecognizer?.stopListening()
        resumeWakeWordListening()
    }

    fun stopAllAudioProcessing() {
        speechRecognizer?.stopListening()
        wakeWordDetector?.stopListening()
        ttsManager?.stop()
        _assistantStatus.value = _assistantStatus.value.copy(
            visualState = AssistantVisualState.IDLE,
            isMicActive = false,
            statusMessage = "Microphone muted (Emergency shutdown)"
        )
    }

    private fun handleRecognizedSpeech(text: String) {
        if (text.isBlank()) {
            _assistantStatus.value = _assistantStatus.value.copy(
                visualState = AssistantVisualState.IDLE,
                isMicActive = false,
                statusMessage = "Ready • Say \"Hey NEXOR\" or tap mic"
            )
            resumeWakeWordListening()
            return
        }

        // Strip wake phrase prefix if user spoke "Hey NEXOR ..." or "Hey NR ..."
        val cleanCommand = text.replace(Regex("^(?:hey\\s+nexor|hey\\s+nr|nexor|nexora)[,\\s]+", RegexOption.IGNORE_CASE), "").trim().ifBlank { text.trim() }

        scope.launch(Dispatchers.Main) {
            val settings = preferencesRepository.settingsFlow.first()

            _assistantStatus.value = _assistantStatus.value.copy(
                visualState = AssistantVisualState.PROCESSING,
                lastRecognizedText = cleanCommand,
                statusMessage = "Processing \"$cleanCommand\"…"
            )

            // Save user message to chat history if conversation memory is enabled
            if (settings.conversationMemoryEnabled) {
                chatRepository.addMessage(sender = "USER", message = cleanCommand, isVoice = true)
            }

            // 1. Check for Pending Confirmation Action ("yes", "send", "confirm", "theek hai" / "cancel", "no")
            val pending = pendingAction
            if (pending != null) {
                handlePendingConfirmation(cleanCommand, pending)
                return@launch
            }

            // 2. Try Local Intent Engine first (instant execution for phone controls, WhatsApp, SMS, alarms, battery, time)
            val startTime = System.currentTimeMillis()
            val memories = memoryRepository.getMemoriesSnapshot()
            val localResult = localIntentEngine.processIntent(cleanCommand, memories)

            if (localResult.handled) {
                val latency = System.currentTimeMillis() - startTime
                _assistantStatus.value = _assistantStatus.value.copy(lastInferenceLatencyMs = latency)

                if (localResult.requiresConfirmation && localResult.pendingAction != null) {
                    pendingAction = localResult.pendingAction
                    _assistantStatus.value = _assistantStatus.value.copy(
                        pendingAction = localResult.pendingAction
                    )
                }
                speakAndDisplayResponse(localResult.speechResponse, localResult.actionType)
                return@launch
            }

            // 3. Multi-Provider AI Engine (Offline Gemma 3 1B, Offline Smart, Local Server, or Cloud)
            try {
                val chatHistory = if (settings.conversationMemoryEnabled) {
                    chatRepository.getRecentMessagesList(6)
                } else emptyList()

                val aiResponse = multiProviderAiEngine.generateResponse(
                    userPrompt = cleanCommand,
                    conversationHistory = chatHistory,
                    personalMemories = memories,
                    settings = settings
                )
                val latency = liteRtLmEngine?.lastInferenceLatencyMs ?: (System.currentTimeMillis() - startTime)
                _assistantStatus.value = _assistantStatus.value.copy(lastInferenceLatencyMs = latency)

                val actionTag = if (settings.aiProvider == "OFFLINE_GEMMA") "OFFLINE_GEMMA_RESPONSE" else "AI_CONVERSATION"
                speakAndDisplayResponse(aiResponse, actionTag)
            } catch (e: Exception) {
                Log.w(TAG, "AI processing failed: ${e.message}")
                val fallbackResponse = multiProviderAiEngine.generateOfflineResponse(cleanCommand, memories)
                val latency = System.currentTimeMillis() - startTime
                _assistantStatus.value = _assistantStatus.value.copy(lastInferenceLatencyMs = latency)
                speakAndDisplayResponse(fallbackResponse, "OFFLINE_RESPONSE")
            }
        }
    }

    private fun handlePendingConfirmation(response: String, action: PendingConfirmationAction) {
        val clean = response.lowercase().trim()
        val isConfirmed = clean.contains("yes") || clean.contains("send") || clean.contains("confirm") ||
                clean.contains("haan") || clean.contains("bhej do") || clean.contains("ok") || clean.contains("theek hai")
        val isCancelled = clean.contains("no") || clean.contains("cancel") || clean.contains("nahi") || clean.contains("mat bhejo")

        pendingAction = null
        _assistantStatus.value = _assistantStatus.value.copy(pendingAction = null)

        if (isConfirmed) {
            when (action) {
                is PendingConfirmationAction.SendWhatsAppMessage -> {
                    val draft = WhatsAppMessageDraft(action.recipientOrGroup, action.message)
                    val (success, reply) = whatsAppController.sendConfirmedMessage(draft)
                    speakAndDisplayResponse(reply, "WHATSAPP_SENT")
                }
                is PendingConfirmationAction.SendSms -> {
                    val (success, reply) = phoneControl.sendSms(action.recipientOrNumber, action.message)
                    speakAndDisplayResponse(reply, "SMS_SENT")
                }
                is PendingConfirmationAction.CallContact -> {
                    val (success, reply) = phoneControl.makeCall(action.phoneNumber ?: action.contactName)
                    speakAndDisplayResponse(reply, "CALL_PLACED")
                }
                is PendingConfirmationAction.ClearMemory -> {
                    scope.launch { memoryRepository.clearAll() }
                    speakAndDisplayResponse("All personal memory records have been erased from this device.", "MEMORY_CLEARED")
                }
                is PendingConfirmationAction.DeleteNote -> {
                    scope.launch { noteRepository.deleteNoteById(action.noteId) }
                    speakAndDisplayResponse("Note \"${action.noteTitle}\" has been deleted.", "NOTE_DELETED")
                }
            }
        } else if (isCancelled) {
            speakAndDisplayResponse("Action cancelled.", "CANCELLED")
        } else {
            speakAndDisplayResponse("I didn't catch your confirmation. Action cancelled for security.", "CANCELLED")
        }
    }

    private fun speakAndDisplayResponse(responseText: String, actionType: String) {
        scope.launch(Dispatchers.Main) {
            val settings = preferencesRepository.settingsFlow.first()
            if (settings.conversationMemoryEnabled) {
                chatRepository.addMessage(sender = "NEXOR", message = responseText, isVoice = true, intentAction = actionType)
            }

            if (!settings.spokenResponseEnabled) {
                _assistantStatus.value = _assistantStatus.value.copy(
                    visualState = AssistantVisualState.IDLE,
                    currentSpokenText = responseText,
                    statusMessage = "Ready • Say \"Hey NEXOR\" or tap mic"
                )
                resumeWakeWordListening()
                return@launch
            }

            _assistantStatus.value = _assistantStatus.value.copy(
                visualState = AssistantVisualState.SPEAKING,
                currentSpokenText = responseText,
                statusMessage = "Speaking…"
            )

            ttsManager?.speak(
                text = responseText,
                speechRate = settings.speechRate,
                speechPitch = settings.speechPitch,
                languageCode = settings.ttsLanguage,
                voiceName = settings.ttsVoiceName.ifBlank { null },
                sentencePauseMs = settings.sentencePauseMs,
                onStart = {
                    _assistantStatus.value = _assistantStatus.value.copy(
                        visualState = AssistantVisualState.SPEAKING
                    )
                },
                onDone = {
                    _assistantStatus.value = _assistantStatus.value.copy(
                        visualState = AssistantVisualState.IDLE,
                        isMicActive = false,
                        statusMessage = "Ready • Say \"Hey NEXOR\" or tap mic"
                    )
                    resumeWakeWordListening()
                }
            )
        }
    }

    private fun startWakeWordListening(sensitivity: Float) {
        scope.launch {
            val settings = preferencesRepository.settingsFlow.first()
            if (!settings.emergencyMicMute && settings.wakeWordEnabled) {
                wakeWordDetector?.startListening(scope, sensitivity)
            }
        }
    }

    private fun pauseWakeWordListening() {
        wakeWordDetector?.stopListening()
    }

    private fun resumeWakeWordListening() {
        scope.launch {
            val settings = preferencesRepository.settingsFlow.first()
            if (!settings.emergencyMicMute && settings.wakeWordEnabled) {
                wakeWordDetector?.startListening(scope, settings.wakeWordSensitivity)
            }
        }
    }

    fun shutdown() {
        speechRecognizer?.destroy()
        wakeWordDetector?.stopListening()
        ttsManager?.shutdown()
        isInitialized = false
    }
}
