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
import com.example.engine.control.action.ActionEngines
import com.example.engine.control.action.ActionExecutionResult
import com.example.engine.control.action.ActionRegistry
import com.example.engine.control.action.ActionRequest
import com.example.engine.control.action.ActionState
import com.example.engine.control.action.VerificationStatus
import com.example.engine.voice.AudioFeatures
import com.example.engine.voice.SpeakerVerifier
import com.example.engine.voice.SpeechRecognitionManager
import com.example.engine.voice.TextToSpeechManager
import com.example.engine.voice.WakeWordDetector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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

    val actionEngines = ActionEngines(
        context = context,
        phoneControl = phoneControl,
        whatsApp = whatsAppController,
        noteRepository = noteRepository,
        memoryRepository = memoryRepository
    )
    val actionRegistry = ActionRegistry(actionEngines)

    private val _assistantStatus = MutableStateFlow(AssistantStatus())
    val assistantStatus: StateFlow<AssistantStatus> = _assistantStatus.asStateFlow()

    private val _audioWaveRms = MutableStateFlow(0f)
    val audioWaveRms: StateFlow<Float> = _audioWaveRms.asStateFlow()

    private var speechRecognizer: SpeechRecognitionManager? = null
    var ttsManager: TextToSpeechManager? = null
        private set
    var wakeWordDetector: WakeWordDetector? = null
        private set

    private var isInitialized = false

    // Authoritative Voice Session Counter & ID
    private var sessionCounter = 0L
    @Volatile
    private var currentSessionId: Long = 0L

    private var pendingAction: PendingConfirmationAction? = null
    private var currentActionRequestId: String? = null
    private var waitingTransitionJob: Job? = null

    private fun nextSessionId(): Long {
        sessionCounter++
        currentSessionId = sessionCounter
        return currentSessionId
    }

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
            onReadyForSpeech = { sessId ->
                if (sessId != currentSessionId) return@SpeechRecognitionManager
                _assistantStatus.value = _assistantStatus.value.copy(
                    visualState = AssistantVisualState.LISTENING,
                    isMicActive = true,
                    statusMessage = "Listening to you…",
                    currentSessionId = sessId
                )
            },
            onRmsChanged = { rms ->
                _audioWaveRms.value = rms.coerceAtLeast(0f)
            },
            onPartialResult = { partial, sessId ->
                if (sessId != currentSessionId) return@SpeechRecognitionManager
                _assistantStatus.value = _assistantStatus.value.copy(
                    lastRecognizedText = partial
                )
            },
            onFinalResult = { text, sessId ->
                _audioWaveRms.value = 0f
                if (sessId != currentSessionId) {
                    Log.d(TAG, "Ignoring final recognition result for stale session $sessId (active: $currentSessionId)")
                    return@SpeechRecognitionManager
                }
                if (_assistantStatus.value.visualState == AssistantVisualState.SPEAKING) {
                    Log.d(TAG, "Ignoring final recognition result during active SPEAKING state to prevent echo")
                    return@SpeechRecognitionManager
                }
                handleRecognizedSpeech(text, isVoice = true)
            },
            onError = { code, errorMsg, sessId ->
                _audioWaveRms.value = 0f
                if (sessId != currentSessionId) return@SpeechRecognitionManager
                Log.w(TAG, "SpeechRecognizer reported error: $errorMsg for session $sessId")
                if (_assistantStatus.value.visualState == AssistantVisualState.LISTENING) {
                    _assistantStatus.value = _assistantStatus.value.copy(
                        visualState = AssistantVisualState.IDLE,
                        isMicActive = false,
                        statusMessage = "Ready • Say \"Hey NEXOR\" or tap mic",
                        lastRecognitionError = errorMsg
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

        // Populate initial hardware audio feature diagnostics
        _assistantStatus.value = _assistantStatus.value.copy(
            hardwareEchoCancellationSupported = wakeWordDetector?.isEchoCancellationSupported ?: false,
            hardwareNoiseSuppressionSupported = wakeWordDetector?.isNoiseSuppressionSupported ?: false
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

            // If TTS is speaking, reject wake-word to prevent self-triggering
            if (ttsManager?.isSpeaking() == true || _assistantStatus.value.visualState == AssistantVisualState.SPEAKING) {
                Log.d(TAG, "Wake word trigger rejected: TTS is actively speaking")
                return@launch
            }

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
            waitingTransitionJob?.cancel()
            pauseWakeWordListening()
            ttsManager?.stop()

            val newSession = nextSessionId()
            _assistantStatus.value = _assistantStatus.value.copy(
                visualState = AssistantVisualState.LISTENING,
                isMicActive = true,
                statusMessage = "Hey! How can I help you?",
                currentSessionId = newSession
            )
            speechRecognizer?.startListening(newSession, settings.ttsLanguage)
        }
    }

    fun startManualListening() {
        scope.launch(Dispatchers.Main) {
            val settings = preferencesRepository.settingsFlow.first()
            if (settings.emergencyMicMute) return@launch

            waitingTransitionJob?.cancel()
            pauseWakeWordListening()
            ttsManager?.stop()

            val newSession = nextSessionId()
            _assistantStatus.value = _assistantStatus.value.copy(
                visualState = AssistantVisualState.LISTENING,
                isMicActive = true,
                statusMessage = "Listening…",
                currentSessionId = newSession
            )
            speechRecognizer?.startListening(newSession, settings.ttsLanguage)
        }
    }

    fun stopManualListening() {
        waitingTransitionJob?.cancel()
        speechRecognizer?.stopListening()
        _assistantStatus.value = _assistantStatus.value.copy(
            visualState = AssistantVisualState.IDLE,
            isMicActive = false,
            statusMessage = "Ready • Say \"Hey NEXOR\" or tap mic"
        )
        resumeWakeWordListening()
    }

    fun stopSpeaking() {
        waitingTransitionJob?.cancel()
        ttsManager?.stop()
        _assistantStatus.value = _assistantStatus.value.copy(
            visualState = AssistantVisualState.IDLE,
            isTtsSpeaking = false,
            statusMessage = "Ready • Say \"Hey NEXOR\" or tap mic"
        )
        resumeWakeWordListening()
    }

    fun stopAllAudioProcessing() {
        waitingTransitionJob?.cancel()
        speechRecognizer?.stopListening()
        wakeWordDetector?.stopListening()
        ttsManager?.stop()
        _assistantStatus.value = _assistantStatus.value.copy(
            visualState = AssistantVisualState.IDLE,
            isMicActive = false,
            isTtsSpeaking = false,
            statusMessage = "Microphone muted (Emergency shutdown)"
        )
    }

    /**
     * Clean public entry point for text or voice command dispatch.
     */
    fun processCommand(commandText: String, isVoice: Boolean = false) {
        handleRecognizedSpeech(commandText, isVoice)
    }

    private fun handleRecognizedSpeech(text: String, isVoice: Boolean) {
        waitingTransitionJob?.cancel()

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
                isMicActive = false,
                lastRecognizedText = cleanCommand,
                statusMessage = "Processing \"$cleanCommand\"…"
            )

            // Save user message to chat history if conversation memory is enabled
            if (settings.conversationMemoryEnabled) {
                chatRepository.addMessage(sender = "USER", message = cleanCommand, isVoice = isVoice)
            }

            // 1. Check for Pending Confirmation Action ("yes", "send", "confirm", "theek hai" / "cancel", "no", "nahi")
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
                _assistantStatus.value = _assistantStatus.value.copy(
                    lastInferenceLatencyMs = latency,
                    lastActionId = localResult.actionId,
                    lastActionStatus = if (localResult.requiresConfirmation) "PENDING_APPROVAL" else "EXECUTED"
                )

                if (localResult.requiresConfirmation && localResult.pendingAction != null) {
                    pendingAction = localResult.pendingAction
                    // Create structured ActionRequest in ActionRegistry
                    val reqResult = actionRegistry.createActionRequest(
                        actionId = localResult.actionId,
                        parameters = localResult.parameters,
                        actionTitle = localResult.pendingAction.actionTitle,
                        targetRecipient = localResult.pendingAction.targetRecipient,
                        actionContent = localResult.pendingAction.actionContent,
                        consequences = localResult.pendingAction.consequences
                    )
                    currentActionRequestId = reqResult.getOrNull()?.requestId

                    _assistantStatus.value = _assistantStatus.value.copy(
                        pendingAction = localResult.pendingAction
                    )
                } else {
                    // Record direct action in ActionRegistry audit log
                    actionRegistry.executeDirectAction(localResult.actionId, localResult.parameters)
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
                _assistantStatus.value = _assistantStatus.value.copy(
                    lastInferenceLatencyMs = latency,
                    lastActionId = "AI_QUERY",
                    lastActionStatus = "SUCCESS"
                )

                val actionTag = if (settings.aiProvider == "OFFLINE_GEMMA") "OFFLINE_GEMMA_RESPONSE" else "AI_CONVERSATION"
                speakAndDisplayResponse(aiResponse, actionTag)
            } catch (e: Exception) {
                Log.w(TAG, "AI processing failed: ${e.message}")
                val fallbackResponse = multiProviderAiEngine.generateOfflineResponse(cleanCommand, memories)
                val latency = System.currentTimeMillis() - startTime
                _assistantStatus.value = _assistantStatus.value.copy(
                    lastInferenceLatencyMs = latency,
                    lastActionId = "OFFLINE_FALLBACK",
                    lastActionStatus = "SUCCESS"
                )
                speakAndDisplayResponse(fallbackResponse, "OFFLINE_RESPONSE")
            }
        }
    }

    private fun handlePendingConfirmation(response: String, action: PendingConfirmationAction) {
        val clean = response.lowercase().trim()
        val isConfirmed = clean.contains("yes") || clean.contains("send") || clean.contains("confirm") ||
                clean.contains("haan") || clean.contains("bhej do") || clean.contains("ok") || clean.contains("theek hai") ||
                clean.contains("kar do") || clean.contains("call karo") || clean.contains("approve")
        val isCancelled = clean.contains("no") || clean.contains("cancel") || clean.contains("nahi") ||
                clean.contains("mat bhejo") || clean.contains("reject") || clean.contains("ruk jao")

        val reqId = currentActionRequestId
        pendingAction = null
        currentActionRequestId = null
        _assistantStatus.value = _assistantStatus.value.copy(pendingAction = null)

        scope.launch(Dispatchers.Main) {
            if (isConfirmed) {
                // Execute via ActionRegistry pipeline
                if (reqId != null) {
                    val approved = actionRegistry.approveAction(reqId)
                    if (approved) {
                        val execResult = actionRegistry.executeAction(reqId)
                        _assistantStatus.value = _assistantStatus.value.copy(
                            lastActionStatus = execResult.verificationStatus.name,
                            lastVerificationResult = execResult.verificationStatus.name
                        )
                        speakAndDisplayResponse(execResult.message, "ACTION_EXECUTED")
                        return@launch
                    }
                }

                // Fallback direct execution if request ID was not tracked
                when (action) {
                    is PendingConfirmationAction.SendWhatsAppMessage -> {
                        val draft = WhatsAppMessageDraft(action.recipientOrGroup, action.message)
                        val (success, reply) = whatsAppController.sendConfirmedMessage(draft)
                        val msg = if (success) "Opened WhatsApp with your approved draft for ${draft.recipient}. Tap send to dispatch." else reply
                        speakAndDisplayResponse(msg, "WHATSAPP_SENT")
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
                        memoryRepository.clearAll()
                        speakAndDisplayResponse("All personal memory records have been erased from this device.", "MEMORY_CLEARED")
                    }
                    is PendingConfirmationAction.DeleteNote -> {
                        noteRepository.deleteNoteById(action.noteId)
                        speakAndDisplayResponse("Note \"${action.noteTitle}\" has been deleted.", "NOTE_DELETED")
                    }
                }
            } else if (isCancelled) {
                if (reqId != null) {
                    actionRegistry.cancelAction(reqId)
                }
                speakAndDisplayResponse("Action cancelled.", "CANCELLED")
            } else {
                if (reqId != null) {
                    actionRegistry.cancelAction(reqId)
                }
                speakAndDisplayResponse("I didn't catch your confirmation. Action cancelled for security.", "CANCELLED")
            }
        }
    }

    fun modifyPendingActionDraft(newRecipient: String, newMessage: String) {
        val current = pendingAction ?: return
        val updated = when (current) {
            is PendingConfirmationAction.SendWhatsAppMessage ->
                PendingConfirmationAction.SendWhatsAppMessage(newRecipient.trim(), newMessage.trim())
            is PendingConfirmationAction.SendSms ->
                PendingConfirmationAction.SendSms(newRecipient.trim(), newMessage.trim())
            is PendingConfirmationAction.CallContact ->
                PendingConfirmationAction.CallContact(newRecipient.trim(), current.phoneNumber)
            else -> current
        }

        // Invalidate prior approval in ActionRegistry
        currentActionRequestId?.let { reqId ->
            actionRegistry.updateActionDraft(reqId, updated.parameters)
        }

        setPendingAction(updated)
    }

    fun confirmPendingAction() {
        val current = pendingAction ?: return
        handlePendingConfirmation("yes", current)
    }

    fun cancelPendingAction() {
        val current = pendingAction ?: return
        handlePendingConfirmation("cancel", current)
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

            // CRITICAL ECHO PREVENTION: Pause speech recognition and wake word while speaking
            speechRecognizer?.stopListening()
            pauseWakeWordListening()

            _assistantStatus.value = _assistantStatus.value.copy(
                visualState = AssistantVisualState.SPEAKING,
                isTtsSpeaking = true,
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
                        visualState = AssistantVisualState.SPEAKING,
                        isTtsSpeaking = true
                    )
                },
                onDone = {
                    handleSpeakingFinished()
                }
            )
        }
    }

    /**
     * Authoritative transition from SPEAKING -> WAITING -> (Continuous Listening or IDLE).
     */
    private fun handleSpeakingFinished() {
        waitingTransitionJob?.cancel()
        waitingTransitionJob = scope.launch(Dispatchers.Main) {
            val settings = preferencesRepository.settingsFlow.first()

            _assistantStatus.value = _assistantStatus.value.copy(
                visualState = AssistantVisualState.WAITING,
                isTtsSpeaking = false,
                isMicActive = false,
                statusMessage = if (settings.continuousConversationEnabled) "Waiting for speech…" else "Ready"
            )

            if (settings.continuousConversationEnabled && !settings.emergencyMicMute) {
                // Wait 500 ms (400-700ms window prescribed in guidelines) to avoid hearing trailing echo
                delay(550)

                if (_assistantStatus.value.visualState == AssistantVisualState.WAITING && !settings.emergencyMicMute) {
                    val newSession = nextSessionId()
                    _assistantStatus.value = _assistantStatus.value.copy(
                        visualState = AssistantVisualState.LISTENING,
                        isMicActive = true,
                        statusMessage = "Listening…",
                        currentSessionId = newSession
                    )
                    speechRecognizer?.startListening(newSession, settings.ttsLanguage)
                }
            } else {
                _assistantStatus.value = _assistantStatus.value.copy(
                    visualState = AssistantVisualState.IDLE,
                    isMicActive = false,
                    statusMessage = "Ready • Say \"Hey NEXOR\" or tap mic"
                )
                resumeWakeWordListening()
            }
        }
    }

    private fun startWakeWordListening(sensitivity: Float) {
        scope.launch {
            val settings = preferencesRepository.settingsFlow.first()
            if (!settings.emergencyMicMute && settings.wakeWordEnabled) {
                // Do not start wake word if TTS is actively speaking
                if (ttsManager?.isSpeaking() == true || _assistantStatus.value.visualState == AssistantVisualState.SPEAKING) {
                    return@launch
                }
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
                if (ttsManager?.isSpeaking() == true || _assistantStatus.value.visualState == AssistantVisualState.SPEAKING) {
                    return@launch
                }
                wakeWordDetector?.startListening(scope, settings.wakeWordSensitivity)
            }
        }
    }

    fun shutdown() {
        waitingTransitionJob?.cancel()
        speechRecognizer?.destroy()
        wakeWordDetector?.stopListening()
        ttsManager?.shutdown()
        isInitialized = false
    }
}
