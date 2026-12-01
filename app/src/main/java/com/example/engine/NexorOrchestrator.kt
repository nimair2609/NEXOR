package com.example.engine

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.model.AssistantStatus
import com.example.data.model.AssistantVisualState
import com.example.data.model.PendingConfirmationAction
import com.example.data.repository.ChatRepository
import com.example.data.repository.MemoryRepository
import com.example.data.repository.NexorPreferencesRepository
import com.example.data.repository.NoteRepository
import com.example.data.repository.NotificationRepository
import com.example.data.repository.PrivacyAuditRepository
import com.example.data.repository.VoiceAuthRepository
import com.example.engine.ai.ClarificationDecision
import com.example.engine.ai.ConversationContextManager
import com.example.engine.ai.GeminiToolExecutor
import com.example.engine.ai.LiteRtLmEngine
import com.example.engine.ai.LocalIntentFallbackEngine
import com.example.engine.ai.MultiProviderAiEngine
import com.example.engine.ai.PendingClarification
import com.example.engine.ai.ToolExecutionFeedback
import com.example.engine.control.PhoneControlEngine
import com.example.engine.control.WhatsAppController
import com.example.engine.control.WhatsAppMessageDraft
import com.example.engine.control.action.ActionEngines
import com.example.engine.control.action.ActionRegistry
import com.example.engine.search.InternetSearchEngine
import com.example.engine.search.SearchResultItem
import com.example.data.repository.NexorSettings
import com.example.engine.voice.AudioFeatures
import com.example.engine.voice.ElevenLabsTtsEngine
import com.example.engine.voice.SarvamTtsEngine
import com.example.engine.voice.SpeakerVerifier
import com.example.engine.voice.SpeechRecognitionManager
import com.example.engine.voice.TextToSpeechManager
import com.example.engine.voice.WakeWordDetector
import com.example.security.NexorCryptoManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Locale

class NexorOrchestrator(
    private val context: Context,
    private val scope: CoroutineScope,
    private val preferencesRepository: NexorPreferencesRepository,
    private val memoryRepository: MemoryRepository,
    private val noteRepository: NoteRepository,
    private val chatRepository: ChatRepository,
    private val notificationRepository: NotificationRepository,
    private val voiceAuthRepository: VoiceAuthRepository,
    val liteRtLmEngine: LiteRtLmEngine? = null,
    val internetSearchEngine: InternetSearchEngine = InternetSearchEngine(),
    private val privacyAuditRepository: PrivacyAuditRepository? = null
) {
    private val TAG = "NexorOrchestrator"

    val phoneControl = PhoneControlEngine(context)
    val whatsAppController = WhatsAppController(context, notificationRepository)
    private val speakerVerifier = SpeakerVerifier()
    val multiProviderAiEngine = MultiProviderAiEngine(liteRtLmEngine = liteRtLmEngine, context = context)
    private val localIntentEngine = LocalIntentFallbackEngine(
        phoneControlEngine = phoneControl,
        whatsAppController = whatsAppController,
        noteRepository = noteRepository,
        notificationRepository = notificationRepository,
        internetSearchEngine = internetSearchEngine
    )

    val actionEngines = ActionEngines(
        context = context,
        phoneControl = phoneControl,
        whatsApp = whatsAppController,
        noteRepository = noteRepository,
        memoryRepository = memoryRepository,
        notificationRepository = notificationRepository,
        internetSearchEngine = internetSearchEngine,
        preferencesRepository = preferencesRepository
    )
    val actionRegistry = ActionRegistry(actionEngines)
    val contextManager = ConversationContextManager()
    private val cryptoManager = NexorCryptoManager()

    private val _assistantStatus = MutableStateFlow(AssistantStatus())
    val assistantStatus: StateFlow<AssistantStatus> = _assistantStatus.asStateFlow()

    private val _audioWaveRms = MutableStateFlow(0f)
    val audioWaveRms: StateFlow<Float> = _audioWaveRms.asStateFlow()

    private var speechRecognizer: SpeechRecognitionManager? = null
    var ttsManager: TextToSpeechManager? = null
        private set
    val elevenLabsTts = ElevenLabsTtsEngine(context = context, cryptoManager = cryptoManager)
    val sarvamTts = SarvamTtsEngine(context = context, cryptoManager = cryptoManager)
    var wakeWordDetector: WakeWordDetector? = null
        private set

    private var isInitialized = false

    private fun isAnyTtsSpeaking(): Boolean =
        ttsManager?.isSpeaking() == true || elevenLabsTts.isSpeaking() || sarvamTts.isSpeaking()

    private var sessionCounter = 0L
    @Volatile
    private var currentSessionId: Long = 0L

    private var pendingAction: PendingConfirmationAction? = null
    private var currentActionRequestId: String? = null
    private var waitingTransitionJob: Job? = null
    private var activeCommandJob: Job? = null
    @Volatile
    private var lastCommandText: String = ""
    @Volatile
    private var lastCommandTimestampMs: Long = 0L

    @Volatile
    private var lastSearchResults: List<SearchResultItem> = emptyList()

    @Volatile
    private var isEnrollingVoice: Boolean = false

    @Volatile
    private var pendingWakeWordVerification: Boolean = false

    private fun hasRecordAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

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
            onInitSuccess = { Log.d(TAG, "TTS initialized successfully") },
            onInitError = { err -> Log.e(TAG, "TTS initialization error: $err") }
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
                _assistantStatus.value = _assistantStatus.value.copy(lastRecognizedText = partial)
            },
            onFinalResult = { text, sessId ->
                _audioWaveRms.value = 0f
                if (sessId != currentSessionId) {
                    Log.d(TAG, "Ignoring final recognition result for stale session $sessId")
                    return@SpeechRecognitionManager
                }
                if (_assistantStatus.value.visualState == AssistantVisualState.SPEAKING || isAnyTtsSpeaking()) {
                    Log.d(TAG, "Ignoring final recognition result during active SPEAKING state to prevent echo")
                    return@SpeechRecognitionManager
                }
                handleRecognizedSpeech(text, isVoice = true)
            },
            onError = { _, errorMsg, sessId ->
                _audioWaveRms.value = 0f
                if (sessId != currentSessionId) return@SpeechRecognitionManager
                val wasWakeVerify = pendingWakeWordVerification
                pendingWakeWordVerification = false
                Log.w(TAG, "SpeechRecognizer reported error: $errorMsg for session $sessId (wakeVerify=$wasWakeVerify)")
                if (_assistantStatus.value.visualState == AssistantVisualState.LISTENING) {
                    _assistantStatus.value = _assistantStatus.value.copy(
                        visualState = AssistantVisualState.IDLE,
                        isMicActive = false,
                        statusMessage = "Ready • Say \"Hey NR\" or tap mic",
                        lastRecognitionError = if (wasWakeVerify) null else errorMsg
                    )
                }
                resumeWakeWordListening()
            }
        )

        wakeWordDetector = WakeWordDetector(
            context = context,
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

        _assistantStatus.value = _assistantStatus.value.copy(
            hardwareEchoCancellationSupported = wakeWordDetector?.isEchoCancellationSupported ?: false,
            hardwareNoiseSuppressionSupported = wakeWordDetector?.isNoiseSuppressionSupported ?: false
        )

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

        scope.launch(Dispatchers.IO) {
            val existing = liteRtLmEngine?.findExistingModelFile()
            if (existing != null && liteRtLmEngine?.currentState == LiteRtLmEngine.State.UNINITIALIZED) {
                liteRtLmEngine.initialize(existing)
            }
        }
    }

    private fun handleWakeWordTrigger(phrase: String, features: AudioFeatures) {
        scope.launch(Dispatchers.Main) {
            if (!hasRecordAudioPermission()) return@launch
            val settings = preferencesRepository.settingsFlow.first()
            if (settings.emergencyMicMute) return@launch

            if (isAnyTtsSpeaking() || _assistantStatus.value.visualState == AssistantVisualState.SPEAKING) {
                Log.d(TAG, "Wake word trigger rejected: TTS is actively speaking")
                return@launch
            }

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

            waitingTransitionJob?.cancel()
            pauseWakeWordListening()
            ttsManager?.stop()
            elevenLabsTts.stop()
            sarvamTts.stop()

            pendingWakeWordVerification = true
            val newSession = nextSessionId()
            _assistantStatus.value = _assistantStatus.value.copy(
                visualState = AssistantVisualState.LISTENING,
                isMicActive = true,
                isTtsSpeaking = false,
                isTtsPaused = false,
                ttsPlaybackState = "IDLE",
                statusMessage = "Verifying \"Hey NR\"…",
                currentSessionId = newSession
            )
            speechRecognizer?.startListening(
                sessionId = newSession,
                languagePreference = resolveSttLanguage(settings),
                preferOnDevice = true
            )
        }
    }

    fun startManualListening() {
        scope.launch(Dispatchers.Main) {
            if (!hasRecordAudioPermission()) {
                _assistantStatus.value = _assistantStatus.value.copy(
                    visualState = AssistantVisualState.IDLE,
                    isMicActive = false,
                    statusMessage = "Microphone permission required — grant mic access in Settings",
                    lastRecognitionError = "Microphone permission not granted"
                )
                return@launch
            }

            val settings = preferencesRepository.settingsFlow.first()
            if (settings.emergencyMicMute) return@launch

            waitingTransitionJob?.cancel()
            pauseWakeWordListening()
            ttsManager?.stop()
            elevenLabsTts.stop()
            sarvamTts.stop()
            pendingWakeWordVerification = false

            val newSession = nextSessionId()
            _assistantStatus.value = _assistantStatus.value.copy(
                visualState = AssistantVisualState.LISTENING,
                isMicActive = true,
                isTtsSpeaking = false,
                isTtsPaused = false,
                ttsPlaybackState = "IDLE",
                statusMessage = "Listening…",
                currentSessionId = newSession
            )
            speechRecognizer?.startListening(newSession, resolveSttLanguage(settings))
        }
    }

    fun stopManualListening() {
        waitingTransitionJob?.cancel()
        pendingWakeWordVerification = false
        speechRecognizer?.stopListening()
        _assistantStatus.value = _assistantStatus.value.copy(
            visualState = AssistantVisualState.IDLE,
            isMicActive = false,
            statusMessage = "Ready • Say \"Hey NR\" or tap mic"
        )
        resumeWakeWordListening()
    }

    fun pauseSpeaking(): Boolean {
        val pausedElevenLabs = elevenLabsTts.pause()
        val pausedSarvam = if (!pausedElevenLabs) sarvamTts.pause() else false
        val pausedLocal = if (!pausedElevenLabs && !pausedSarvam) (ttsManager?.pause() == true) else false
        if (!pausedElevenLabs && !pausedSarvam && !pausedLocal) return false

        waitingTransitionJob?.cancel()
        _assistantStatus.value = _assistantStatus.value.copy(
            visualState = AssistantVisualState.IDLE,
            isTtsSpeaking = false,
            isTtsPaused = true,
            ttsPlaybackState = "PAUSED",
            statusMessage = "Speech paused • Tap Play to resume"
        )
        return true
    }

    fun resumeSpeaking(): Boolean {
        if (elevenLabsTts.resume()) {
            _assistantStatus.value = _assistantStatus.value.copy(
                visualState = AssistantVisualState.SPEAKING,
                isTtsSpeaking = true,
                isTtsPaused = false,
                ttsPlaybackState = "PLAYING",
                statusMessage = "Speaking (ElevenLabs)…"
            )
            return true
        }
        if (sarvamTts.resume()) {
            _assistantStatus.value = _assistantStatus.value.copy(
                visualState = AssistantVisualState.SPEAKING,
                isTtsSpeaking = true,
                isTtsPaused = false,
                ttsPlaybackState = "PLAYING",
                statusMessage = "Speaking (Sarvam AI)…"
            )
            return true
        }
        if (ttsManager?.resume() == true) {
            _assistantStatus.value = _assistantStatus.value.copy(
                visualState = AssistantVisualState.SPEAKING,
                isTtsSpeaking = true,
                isTtsPaused = false,
                ttsPlaybackState = "PLAYING",
                statusMessage = "Speaking…"
            )
            return true
        }
        val lastSpoken = _assistantStatus.value.currentSpokenText
        if (lastSpoken.isNotBlank()) {
            replayMessage(lastSpoken)
            return true
        }
        return false
    }

    fun interruptSpeakingAndListen() {
        waitingTransitionJob?.cancel()
        elevenLabsTts.interrupt()
        sarvamTts.interrupt()
        ttsManager?.stop()
        _assistantStatus.value = _assistantStatus.value.copy(
            visualState = AssistantVisualState.IDLE,
            isTtsSpeaking = false,
            isTtsPaused = false,
            ttsPlaybackState = "IDLE",
            streamingText = ""
        )
        startManualListening()
    }

    fun stopSpeaking() {
        waitingTransitionJob?.cancel()
        elevenLabsTts.stop()
        sarvamTts.stop()
        ttsManager?.stop()
        _assistantStatus.value = _assistantStatus.value.copy(
            visualState = AssistantVisualState.IDLE,
            isTtsSpeaking = false,
            isTtsPaused = false,
            ttsPlaybackState = "IDLE",
            streamingText = "",
            statusMessage = "Ready • Say \"Hey NR\" or tap mic"
        )
        resumeWakeWordListening()
    }

    fun replayLastResponse() {
        val text = _assistantStatus.value.currentSpokenText
        if (text.isNotBlank()) {
            replayMessage(text)
        }
    }

    fun replayMessage(text: String) {
        if (text.isBlank()) return
        scope.launch(Dispatchers.Main) {
            val settings = preferencesRepository.settingsFlow.first()
            speechRecognizer?.stopListening()
            pauseWakeWordListening()
            waitingTransitionJob?.cancel()
            speakTextWithRouting(
                text = text,
                settings = settings,
                statusLabel = "Replaying response…"
            )
        }
    }

    fun stopAllAudioProcessing() {
        waitingTransitionJob?.cancel()
        pendingWakeWordVerification = false
        speechRecognizer?.stopListening()
        wakeWordDetector?.stopListening()
        elevenLabsTts.stop()
        sarvamTts.stop()
        ttsManager?.stop()
        _assistantStatus.value = _assistantStatus.value.copy(
            visualState = AssistantVisualState.IDLE,
            isMicActive = false,
            isTtsSpeaking = false,
            isTtsPaused = false,
            ttsPlaybackState = "IDLE",
            statusMessage = "Microphone muted (Emergency shutdown)"
        )
    }

    fun processCommand(commandText: String, isVoice: Boolean = false) {
        handleRecognizedSpeech(commandText, isVoice)
    }

    internal fun parseWakePhrase(rawText: String): Pair<Boolean, String> {
        val wakeRegex = Regex(
            "^\\s*(?:hey\\s+nr|hey\\s+n\\s*\\.?\\s*r\\.?|he\\s+nr|hey\\s+anar|hey\\s+enar|hey\\s+nexor|hey\\s+nexora|ok\\s+nr|hi\\s+nr)[,\\s.!?]*",
            RegexOption.IGNORE_CASE
        )
        val match = wakeRegex.find(rawText)
        if (match != null) {
            val trailing = rawText.substring(match.range.last + 1).trim()
            return Pair(true, trailing)
        }
        return Pair(false, rawText.trim())
    }

    private fun handleRecognizedSpeech(text: String, isVoice: Boolean) {
        waitingTransitionJob?.cancel()
        val wasWakeVerify = pendingWakeWordVerification
        pendingWakeWordVerification = false

        if (text.isBlank()) {
            _assistantStatus.value = _assistantStatus.value.copy(
                visualState = AssistantVisualState.IDLE,
                isMicActive = false,
                statusMessage = "Ready • Say \"Hey NR\" or tap mic"
            )
            resumeWakeWordListening()
            return
        }

        if (wasWakeVerify && isVoice) {
            val (matchedWake, trailing) = parseWakePhrase(text)
            if (!matchedWake) {
                Log.d(TAG, "Stage 2 wake verification rejected ambient speech: \"$text\"")
                _assistantStatus.value = _assistantStatus.value.copy(
                    visualState = AssistantVisualState.IDLE,
                    isMicActive = false,
                    statusMessage = "Ready • Say \"Hey NR\" or tap mic"
                )
                resumeWakeWordListening()
                return
            }
            if (trailing.isBlank()) {
                scope.launch(Dispatchers.Main) {
                    val settings = preferencesRepository.settingsFlow.first()
                    val ack = when (resolveSttLanguage(settings)) {
                        "bn-IN" -> "হ্যাঁ, বলুন।"
                        "hi-IN" -> "Haan, boliye."
                        else -> "Yes, I'm listening."
                    }
                    speakAndDisplayResponse(ack, "WAKE_ACKNOWLEDGED")
                }
                return
            }
        }

        // Strip primary wake phrase "Hey NR" and compatible aliases
        val cleanCommand = text.replace(
            Regex("^(?:hey\\s+nr|hey\\s+n\\s*\\.?\\s*r\\.?|he\\s+nr|hey\\s+anar|hey\\s+enar|hey\\s+nexor|hey\\s+nexora|nexor|nexora|nr)[,\\s]+", RegexOption.IGNORE_CASE),
            ""
        ).trim().ifBlank { text.trim() }

        val now = System.currentTimeMillis()
        if (activeCommandJob?.isActive == true &&
            cleanCommand.equals(lastCommandText, ignoreCase = true) &&
            (now - lastCommandTimestampMs) < 800L
        ) {
            Log.d(TAG, "Ignoring duplicate rapid command submission: $cleanCommand")
            return
        }
        lastCommandText = cleanCommand
        lastCommandTimestampMs = now
        activeCommandJob?.cancel()

        activeCommandJob = scope.launch(Dispatchers.Main) {
            val settings = preferencesRepository.settingsFlow.first()

            _assistantStatus.value = _assistantStatus.value.copy(
                visualState = AssistantVisualState.PROCESSING,
                isMicActive = false,
                lastRecognizedText = cleanCommand,
                streamingText = "",
                lastAiError = null,
                statusMessage = "Processing \"$cleanCommand\"…"
            )

            if (settings.conversationMemoryEnabled) {
                chatRepository.addMessage(sender = "USER", message = cleanCommand, isVoice = isVoice)
            }

            // 1. Check for Pending Confirmation Action
            val pending = pendingAction
            if (pending != null) {
                handlePendingConfirmation(cleanCommand, pending)
                return@launch
            }

            // 1b. Check for Pending Clarification (e.g. music style or multi-contact disambiguation)
            val pendingClarif = contextManager.pendingClarification
            if (pendingClarif != null && handlePendingClarification(cleanCommand, pendingClarif)) {
                return@launch
            }

            // 1c. Resolve short-term contextual references ("that app", "call him", "that song")
            var resolvedCommand = contextManager.resolveReferences(cleanCommand)
            val lowerResolved = resolvedCommand.lowercase(Locale.ROOT)
            val lastMusic = contextManager.lastMusicQuery
            if (!lastMusic.isNullOrBlank() &&
                (lowerResolved == "play that song" || lowerResolved == "play that song again" ||
                    lowerResolved == "play the same song" || lowerResolved == "play it again")
            ) {
                resolvedCommand = "play $lastMusic"
            }

            // 2. Local Intent Engine & Live Web Search
            val startTime = System.currentTimeMillis()
            val memories = memoryRepository.getMemoriesSnapshot()
            val localResult = localIntentEngine.processIntent(resolvedCommand, memories)

            if (localResult.handled) {
                val latency = System.currentTimeMillis() - startTime
                if (!localResult.searchResultsJson.isNullOrBlank()) {
                    lastSearchResults = InternetSearchEngine.deserializeResults(localResult.searchResultsJson)
                    privacyAuditRepository?.logEvent("SEARCH_QUERY", "Live search query: ${localResult.parameters["query"] ?: resolvedCommand}")
                }

                updateContextFromLocalResult(localResult)

                if (localResult.requiresConfirmation && localResult.pendingAction != null) {
                    pendingAction = localResult.pendingAction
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
                        lastInferenceLatencyMs = latency,
                        lastActionId = localResult.actionId,
                        lastActionStatus = "PENDING_APPROVAL",
                        pendingAction = localResult.pendingAction
                    )
                } else {
                    val auditRes = actionRegistry.recordPreExecutedAction(
                        actionId = localResult.actionId,
                        parameters = localResult.parameters,
                        message = localResult.speechResponse,
                        success = localResult.success
                    )
                    _assistantStatus.value = _assistantStatus.value.copy(
                        lastInferenceLatencyMs = latency,
                        lastActionId = localResult.actionId,
                        lastActionStatus = if (localResult.success) "EXECUTED" else "FAILED",
                        lastVerificationResult = auditRes.verificationStatus.name
                    )
                }

                speakAndDisplayResponse(
                    responseText = localResult.speechResponse,
                    actionType = localResult.actionType,
                    searchResultsJson = localResult.searchResultsJson
                )
                return@launch
            }

            // 3. Multi-Provider AI Engine (Sarvam, Firebase AI Logic Gemini, Offline Gemma 3, Offline Smart, Groq, Local Server)
            try {
                val chatHistory = if (settings.conversationMemoryEnabled) {
                    chatRepository.getRecentMessagesList(8)
                } else emptyList()
                val contextSummary = contextManager.buildPromptContextSummary()

                if (settings.aiProvider.equals("GEMINI", ignoreCase = true)) {
                    val turn = multiProviderAiEngine.generateGeminiTurnWithTools(
                        userPrompt = resolvedCommand,
                        conversationHistory = chatHistory,
                        personalMemories = memories,
                        settings = settings,
                        recentSearchContext = lastSearchResults,
                        toolExecutor = createGeminiToolExecutor(),
                        contextSummary = contextSummary,
                        onPartialToken = { partial ->
                            _assistantStatus.value = _assistantStatus.value.copy(
                                streamingText = partial,
                                aiConnectionState = "STREAMING",
                                statusMessage = "NEXOR is responding…"
                            )
                        }
                    )

                    val latency = System.currentTimeMillis() - startTime
                    if (!turn.searchResultsJson.isNullOrBlank()) {
                        lastSearchResults = InternetSearchEngine.deserializeResults(turn.searchResultsJson)
                    }

                    if (turn.pendingConfirmation != null) {
                        pendingAction = turn.pendingConfirmation
                        val reqResult = actionRegistry.createActionRequest(
                            actionId = turn.actionId,
                            parameters = turn.actionParameters,
                            actionTitle = turn.pendingConfirmation.actionTitle,
                            targetRecipient = turn.pendingConfirmation.targetRecipient,
                            actionContent = turn.pendingConfirmation.actionContent,
                            consequences = turn.pendingConfirmation.consequences
                        )
                        currentActionRequestId = reqResult.getOrNull()?.requestId
                    }

                    _assistantStatus.value = _assistantStatus.value.copy(
                        streamingText = "",
                        lastInferenceLatencyMs = latency,
                        lastActionId = turn.actionId,
                        lastActionStatus = if (turn.pendingConfirmation != null) "PENDING_APPROVAL" else if (turn.isSuccess) "SUCCESS" else "FAILED",
                        pendingAction = turn.pendingConfirmation,
                        aiConnectionState = if (turn.isSuccess) "READY" else "ERROR",
                        lastAiError = turn.errorMessage
                    )

                    speakAndDisplayResponse(
                        responseText = turn.responseText,
                        actionType = turn.actionId,
                        searchResultsJson = turn.searchResultsJson
                    )
                } else {
                    val aiResponse = multiProviderAiEngine.generateResponse(
                        userPrompt = resolvedCommand,
                        conversationHistory = chatHistory,
                        personalMemories = memories,
                        settings = settings,
                        recentSearchContext = lastSearchResults,
                        contextSummary = contextSummary
                    )
                    val latency = liteRtLmEngine?.lastInferenceLatencyMs ?: (System.currentTimeMillis() - startTime)
                    val directive = multiProviderAiEngine.parseAiActionDirective(aiResponse)

                    if (directive.toolName != null) {
                        val toolName = directive.toolName
                        val validation = multiProviderAiEngine.geminiAiEngine.validateToolArguments(toolName, directive.args)
                        if (validation.isSuccess) {
                            val feedback = createGeminiToolExecutor().executeTool(toolName, validation.getOrThrow())
                            if (!feedback.searchResultsJson.isNullOrBlank()) {
                                lastSearchResults = InternetSearchEngine.deserializeResults(feedback.searchResultsJson)
                            }
                            if (feedback.pendingConfirmation != null) {
                                pendingAction = feedback.pendingConfirmation
                                val reqResult = actionRegistry.createActionRequest(
                                    actionId = feedback.actionId,
                                    parameters = feedback.parameters,
                                    actionTitle = feedback.pendingConfirmation.actionTitle,
                                    targetRecipient = feedback.pendingConfirmation.targetRecipient,
                                    actionContent = feedback.pendingConfirmation.actionContent,
                                    consequences = feedback.pendingConfirmation.consequences
                                )
                                currentActionRequestId = reqResult.getOrNull()?.requestId
                            }
                            _assistantStatus.value = _assistantStatus.value.copy(
                                streamingText = "",
                                lastInferenceLatencyMs = latency,
                                lastActionId = feedback.actionId,
                                lastActionStatus = if (feedback.pendingConfirmation != null) "PENDING_APPROVAL" else if (feedback.success) "SUCCESS" else "FAILED",
                                pendingAction = feedback.pendingConfirmation,
                                aiConnectionState = "READY",
                                lastAiError = null
                            )
                            val informationalActions = setOf(
                                ActionRegistry.ACTION_WEB_SEARCH,
                                ActionRegistry.ACTION_GET_AGENDA,
                                ActionRegistry.ACTION_GET_TIME,
                                ActionRegistry.ACTION_FIND_CONTACT,
                                ActionRegistry.ACTION_PLAY_MUSIC
                            )
                            val finalReply = if (feedback.success &&
                                feedback.pendingConfirmation == null &&
                                feedback.actionId !in informationalActions &&
                                directive.spokenText.isNotBlank()
                            ) {
                                directive.spokenText
                            } else {
                                feedback.summary
                            }
                            speakAndDisplayResponse(
                                responseText = finalReply,
                                actionType = feedback.actionId,
                                searchResultsJson = feedback.searchResultsJson
                            )
                        } else {
                            val reason = validation.exceptionOrNull()?.message ?: "Unsafe or invalid tool arguments"
                            _assistantStatus.value = _assistantStatus.value.copy(
                                streamingText = "",
                                lastInferenceLatencyMs = latency,
                                lastActionId = "TOOL_BLOCKED",
                                lastActionStatus = "FAILED",
                                aiConnectionState = "READY",
                                lastAiError = reason
                            )
                            speakAndDisplayResponse("I couldn't run that action safely: $reason.", "TOOL_BLOCKED")
                        }
                    } else {
                        val actionTag = if (settings.aiProvider == "OFFLINE_GEMMA") "OFFLINE_GEMMA_RESPONSE" else "AI_CONVERSATION"
                        val cleanReply = directive.spokenText.ifBlank { aiResponse }
                        _assistantStatus.value = _assistantStatus.value.copy(
                            streamingText = "",
                            lastInferenceLatencyMs = latency,
                            lastActionId = "AI_QUERY",
                            lastActionStatus = "SUCCESS",
                            aiConnectionState = "READY",
                            lastAiError = null
                        )
                        speakAndDisplayResponse(cleanReply, actionTag)
                    }
                }
            } catch (e: CancellationException) {
                _assistantStatus.value = _assistantStatus.value.copy(streamingText = "")
                throw e
            } catch (e: Exception) {
                val safeError = cryptoManager.sanitizeErrorMessage(e, "Cloud AI unavailable")
                val providerLabel = when (settings.aiProvider.uppercase(Locale.ROOT)) {
                    "SARVAM" -> "Sarvam AI"
                    "GEMINI" -> "Gemini"
                    "GROQ" -> "Groq"
                    else -> settings.aiProvider
                }
                val friendlyError = when {
                    e is TimeoutCancellationException || safeError.contains("timeout", ignoreCase = true) ->
                        "Request timed out. Switching to offline fallback."
                    safeError.contains("429") || safeError.contains("quota", ignoreCase = true) ->
                        "$providerLabel quota limit reached right now. Using offline fallback."
                    safeError.contains("app check", ignoreCase = true) || safeError.contains("403") ->
                        "Firebase App Check verification failed. Using offline fallback."
                    safeError.contains("network", ignoreCase = true) || safeError.contains("unavailable", ignoreCase = true) || e is java.io.IOException ->
                        "Network unavailable. Running offline fallback."
                    else -> "$providerLabel unavailable ($safeError). Using offline fallback."
                }
                Log.w(TAG, "AI processing failed: $safeError")

                val fallbackResponse = multiProviderAiEngine.generateOfflineResponse(
                    prompt = resolvedCommand,
                    memories = memories,
                    recentSearchContext = lastSearchResults
                )
                val latency = System.currentTimeMillis() - startTime
                _assistantStatus.value = _assistantStatus.value.copy(
                    streamingText = "",
                    lastInferenceLatencyMs = latency,
                    lastActionId = "OFFLINE_FALLBACK",
                    lastActionStatus = "FALLBACK",
                    aiConnectionState = if (friendlyError.contains("Network", ignoreCase = true)) "OFFLINE" else "ERROR",
                    lastAiError = friendlyError
                )
                speakAndDisplayResponse(
                    responseText = fallbackResponse,
                    actionType = "OFFLINE_RESPONSE"
                )
            }
        }
    }

    private fun updateContextFromLocalResult(result: com.example.data.model.CommandResult) {
        contextManager.setClarification(result.clarification)
        when (result.actionId) {
            ActionRegistry.ACTION_OPEN_APP -> result.parameters["appName"]?.let { contextManager.recordAppOpened(it) }
            ActionRegistry.ACTION_CALL_CONTACT,
            ActionRegistry.ACTION_FIND_CONTACT,
            ActionRegistry.ACTION_SEND_SMS,
            ActionRegistry.ACTION_SEND_WHATSAPP -> {
                val cName = result.parameters["contact"] ?: result.parameters["recipient"] ?: result.parameters["query"]
                val cNum = (result.pendingAction as? PendingConfirmationAction.CallContact)?.phoneNumber
                    ?: (result.pendingAction as? PendingConfirmationAction.SendSms)?.recipientOrNumber
                if (!cName.isNullOrBlank()) contextManager.recordContactReferenced(cName, cNum)
            }
            ActionRegistry.ACTION_PLAY_MUSIC -> result.parameters["query"]?.let { contextManager.recordMusicQuery(it) }
            ActionRegistry.ACTION_WEB_SEARCH -> result.parameters["query"]?.let { contextManager.recordSearchQuery(it) }
        }
    }

    private suspend fun handlePendingClarification(
        userReply: String,
        clarification: PendingClarification
    ): Boolean {
        when (clarification) {
            is PendingClarification.MusicStyle -> {
                val decision = contextManager.classifyYesNo(userReply)
                if (decision == ClarificationDecision.AFFIRMATIVE) {
                    contextManager.clearClarification()
                    val (success, msg) = phoneControl.playMusic(clarification.suggestedQuery)
                    contextManager.recordMusicQuery(clarification.suggestedQuery)
                    actionRegistry.recordPreExecutedAction(
                        ActionRegistry.ACTION_PLAY_MUSIC,
                        mapOf("query" to clarification.suggestedQuery),
                        msg,
                        success
                    )
                    _assistantStatus.value = _assistantStatus.value.copy(
                        lastActionId = ActionRegistry.ACTION_PLAY_MUSIC,
                        lastActionStatus = if (success) "EXECUTED" else "FAILED"
                    )
                    speakAndDisplayResponse(msg, "PLAY_MUSIC")
                    return true
                } else if (decision == ClarificationDecision.NEGATIVE) {
                    contextManager.clearClarification()
                    speakAndDisplayResponse(
                        "No problem. Which mood, artist, or song would you prefer instead?",
                        "MUSIC_CLARIFICATION_DECLINED"
                    )
                    return true
                } else {
                    val lower = userReply.lowercase(Locale.ROOT).trim()
                    val newCommandStarts = listOf("open ", "call ", "what ", "check ", "set ", "turn ", "search ", "remind ", "send ", "text ", "find ")
                    val wordCount = lower.split(Regex("\\s+")).size
                    if (wordCount <= 4 && newCommandStarts.none { lower.startsWith(it) }) {
                        contextManager.clearClarification()
                        val combinedQuery = "$userReply ${clarification.originalQuery}".trim()
                        val (success, msg) = phoneControl.playMusic(combinedQuery)
                        contextManager.recordMusicQuery(combinedQuery)
                        actionRegistry.recordPreExecutedAction(
                            ActionRegistry.ACTION_PLAY_MUSIC,
                            mapOf("query" to combinedQuery),
                            msg,
                            success
                        )
                        _assistantStatus.value = _assistantStatus.value.copy(
                            lastActionId = ActionRegistry.ACTION_PLAY_MUSIC,
                            lastActionStatus = if (success) "EXECUTED" else "FAILED"
                        )
                        speakAndDisplayResponse(msg, "PLAY_MUSIC")
                        return true
                    }
                    contextManager.clearClarification()
                    return false
                }
            }
            is PendingClarification.ContactSelection -> {
                if (contextManager.classifyYesNo(userReply) == ClarificationDecision.NEGATIVE) {
                    contextManager.clearClarification()
                    speakAndDisplayResponse("Cancelled contact lookup for ${clarification.queryName}.", "CANCELLED")
                    return true
                }
                val selected = contextManager.selectContactCandidate(userReply, clarification.candidates)
                if (selected == null) {
                    contextManager.clearClarification()
                    return false
                }
                contextManager.clearClarification()
                contextManager.recordContactReferenced(selected.displayName, selected.phoneNumber)

                when (clarification.actionKind) {
                    "FIND" -> {
                        val msg = "${selected.displayName}: ${selected.phoneNumber}"
                        actionRegistry.recordPreExecutedAction(
                            ActionRegistry.ACTION_FIND_CONTACT,
                            mapOf("query" to selected.displayName),
                            msg,
                            true
                        )
                        _assistantStatus.value = _assistantStatus.value.copy(
                            lastActionId = ActionRegistry.ACTION_FIND_CONTACT,
                            lastActionStatus = "EXECUTED"
                        )
                        speakAndDisplayResponse(msg, "FIND_CONTACT")
                    }
                    "SMS" -> {
                        val body = clarification.pendingMessage.orEmpty()
                        val pendingSms = PendingConfirmationAction.SendSms(selected.phoneNumber, body)
                        pendingAction = pendingSms
                        val reqResult = actionRegistry.createActionRequest(
                            actionId = ActionRegistry.ACTION_SEND_SMS,
                            parameters = mapOf("recipient" to selected.displayName, "message" to body),
                            actionTitle = pendingSms.actionTitle,
                            targetRecipient = selected.displayName,
                            actionContent = body,
                            consequences = pendingSms.consequences
                        )
                        currentActionRequestId = reqResult.getOrNull()?.requestId
                        _assistantStatus.value = _assistantStatus.value.copy(
                            lastActionId = ActionRegistry.ACTION_SEND_SMS,
                            lastActionStatus = "PENDING_APPROVAL",
                            pendingAction = pendingSms
                        )
                        speakAndDisplayResponse(
                            "I prepared an SMS for ${selected.displayName}: \"$body\". Would you like me to prepare it? Say yes or confirm.",
                            "SMS_SEND"
                        )
                    }
                    else -> {
                        val pendingCall = PendingConfirmationAction.CallContact(selected.displayName, selected.phoneNumber)
                        pendingAction = pendingCall
                        val reqResult = actionRegistry.createActionRequest(
                            actionId = ActionRegistry.ACTION_CALL_CONTACT,
                            parameters = mapOf("contact" to selected.displayName),
                            actionTitle = pendingCall.actionTitle,
                            targetRecipient = selected.displayName,
                            actionContent = pendingCall.actionContent,
                            consequences = pendingCall.consequences
                        )
                        currentActionRequestId = reqResult.getOrNull()?.requestId
                        _assistantStatus.value = _assistantStatus.value.copy(
                            lastActionId = ActionRegistry.ACTION_CALL_CONTACT,
                            lastActionStatus = "PENDING_APPROVAL",
                            pendingAction = pendingCall
                        )
                        speakAndDisplayResponse(
                            "Do you want to place a call to ${selected.displayName}? Say yes or confirm.",
                            "PHONE_CALL"
                        )
                    }
                }
                return true
            }
        }
    }

    private fun createGeminiToolExecutor(): GeminiToolExecutor {
        return object : GeminiToolExecutor {
            override suspend fun executeTool(name: String, validatedArgs: Map<String, String>): ToolExecutionFeedback {
                return when (name) {
                    "open_app" -> {
                        val appName = validatedArgs["app_name"].orEmpty()
                        val (success, msg) = phoneControl.openApp(appName)
                        if (success) contextManager.recordAppOpened(appName)
                        actionRegistry.recordPreExecutedAction(
                            ActionRegistry.ACTION_OPEN_APP,
                            mapOf("appName" to appName),
                            msg,
                            success
                        )
                        ToolExecutionFeedback(success, msg, ActionRegistry.ACTION_OPEN_APP, mapOf("appName" to appName))
                    }
                    "open_settings" -> {
                        val settingType = validatedArgs["setting_type"].orEmpty()
                        val (success, msg) = phoneControl.openDeviceSettings(settingType)
                        actionRegistry.recordPreExecutedAction(
                            ActionRegistry.ACTION_OPEN_SETTINGS,
                            mapOf("type" to settingType),
                            msg,
                            success
                        )
                        ToolExecutionFeedback(success, msg, ActionRegistry.ACTION_OPEN_SETTINGS, mapOf("type" to settingType))
                    }
                    "set_alarm" -> {
                        val hour = validatedArgs["hour"]?.toIntOrNull() ?: 7
                        val minute = validatedArgs["minute"]?.toIntOrNull() ?: 0
                        val label = validatedArgs["label"] ?: "NEXOR Alarm"
                        val (success, msg) = phoneControl.setAlarm(hour, minute, label)
                        val params = mapOf("hour" to hour.toString(), "minute" to minute.toString(), "label" to label)
                        actionRegistry.recordPreExecutedAction(ActionRegistry.ACTION_SET_ALARM, params, msg, success)
                        ToolExecutionFeedback(success, msg, ActionRegistry.ACTION_SET_ALARM, params)
                    }
                    "create_reminder" -> {
                        val title = validatedArgs["title"].orEmpty()
                        val timeHint = validatedArgs["time_hint"].orEmpty()
                        val content = if (timeHint.isBlank()) title else "$title ($timeHint)"
                        noteRepository.saveNote(title = title, content = content, tag = "REMINDER")
                        val (success, msg) = phoneControl.createCalendarReminder(title, timeHint)
                        val params = mapOf("title" to title, "time" to timeHint)
                        actionRegistry.recordPreExecutedAction(ActionRegistry.ACTION_CREATE_REMINDER, params, msg, success)
                        ToolExecutionFeedback(success, msg, ActionRegistry.ACTION_CREATE_REMINDER, params)
                    }
                    "get_agenda" -> {
                        val dayHint = validatedArgs["day_hint"] ?: "TODAY"
                        val (agendaOk, msg) = phoneControl.getAgendaSummary(dayHint, noteRepository.getNotesSnapshot())
                        val params = mapOf("day_hint" to dayHint)
                        actionRegistry.recordPreExecutedAction(ActionRegistry.ACTION_GET_AGENDA, params, msg, agendaOk)
                        ToolExecutionFeedback(agendaOk, msg, ActionRegistry.ACTION_GET_AGENDA, params)
                    }
                    "open_website" -> {
                        val url = validatedArgs["url"].orEmpty()
                        val (success, msg) = phoneControl.openWebsite(url)
                        val params = mapOf("url" to url)
                        actionRegistry.recordPreExecutedAction(ActionRegistry.ACTION_OPEN_WEBSITE, params, msg, success)
                        ToolExecutionFeedback(success, msg, ActionRegistry.ACTION_OPEN_WEBSITE, params)
                    }
                    "dial_phone" -> {
                        val target = validatedArgs["contact_or_number"].orEmpty()
                        val hasDigits = target.any { it.isDigit() }
                        if (!hasDigits && !phoneControl.hasContactsPermission()) {
                            ToolExecutionFeedback(
                                success = false,
                                summary = "I need Contacts permission to look up $target. Please grant Read Contacts or say the phone number.",
                                actionId = ActionRegistry.ACTION_FIND_CONTACT,
                                parameters = mapOf("query" to target)
                            )
                        } else {
                            val candidates = if (hasDigits) emptyList() else phoneControl.findContactCandidates(target, limit = 5)
                            if (candidates.size > 1) {
                                val listing = candidates.mapIndexed { idx, c -> "${idx + 1}. ${c.displayName}" }.joinToString(", ")
                                contextManager.setClarification(
                                    PendingClarification.ContactSelection(
                                        actionKind = "CALL",
                                        queryName = target,
                                        candidates = candidates
                                    )
                                )
                                ToolExecutionFeedback(
                                    success = true,
                                    summary = "I found ${candidates.size} matching contacts: $listing. Which one do you mean?",
                                    actionId = ActionRegistry.ACTION_FIND_CONTACT,
                                    parameters = mapOf("contact" to target)
                                )
                            } else {
                                val resolvedNumber = if (hasDigits) target else candidates.firstOrNull()?.phoneNumber
                                val resolvedName = if (hasDigits) target else candidates.firstOrNull()?.displayName ?: target
                                contextManager.recordContactReferenced(resolvedName, resolvedNumber)
                                val pending = PendingConfirmationAction.CallContact(contactName = resolvedName, phoneNumber = resolvedNumber)
                                val params = mapOf("contact" to resolvedName, "number" to (resolvedNumber ?: ""))
                                ToolExecutionFeedback(
                                    success = true,
                                    summary = "I've prepared a call to $resolvedName. Please review and approve to place the call.",
                                    actionId = ActionRegistry.ACTION_CALL_CONTACT,
                                    parameters = params,
                                    pendingConfirmation = pending
                                )
                            }
                        }
                    }
                    "navigate_maps" -> {
                        val dest = validatedArgs["destination"].orEmpty()
                        val (success, msg) = phoneControl.navigateMaps(dest)
                        val params = mapOf("destination" to dest)
                        actionRegistry.recordPreExecutedAction(ActionRegistry.ACTION_NAVIGATE_MAPS, params, msg, success)
                        ToolExecutionFeedback(success, msg, ActionRegistry.ACTION_NAVIGATE_MAPS, params)
                    }
                    "get_time_date" -> {
                        val msg = "${phoneControl.getCurrentTime()} ${phoneControl.getCurrentDate()}"
                        actionRegistry.recordPreExecutedAction(ActionRegistry.ACTION_GET_TIME, emptyMap(), msg, true)
                        ToolExecutionFeedback(true, msg, ActionRegistry.ACTION_GET_TIME)
                    }
                    "web_search" -> {
                        val query = validatedArgs["query"].orEmpty()
                        val res = internetSearchEngine.search(query)
                        contextManager.recordSearchQuery(query)
                        val json = if (res.results.isNotEmpty()) InternetSearchEngine.deserializeResults(InternetSearchEngine.serializeResults(res.results)).let {
                            InternetSearchEngine.serializeResults(it)
                        } else null
                        privacyAuditRepository?.logEvent("SEARCH_QUERY", "AI live search query: $query")
                        actionRegistry.recordPreExecutedAction(ActionRegistry.ACTION_WEB_SEARCH, mapOf("query" to query), res.summary, res.isSuccess)
                        ToolExecutionFeedback(
                            success = res.isSuccess,
                            summary = res.summary,
                            actionId = ActionRegistry.ACTION_WEB_SEARCH,
                            parameters = mapOf("query" to query),
                            searchResultsJson = json
                        )
                    }
                    "save_user_preference" -> {
                        val title = validatedArgs["title"] ?: "Preference"
                        val content = validatedArgs["content"].orEmpty()
                        val pending = PendingConfirmationAction.SaveMemory(
                            category = "Preference",
                            title = title,
                            content = content
                        )
                        ToolExecutionFeedback(
                            success = true,
                            summary = "Should I remember \"$content\" in your encrypted local memory? Please tap Approve to save.",
                            actionId = ActionRegistry.ACTION_SAVE_MEMORY,
                            parameters = mapOf("category" to "Preference", "title" to title, "content" to content),
                            pendingConfirmation = pending
                        )
                    }
                    "manage_preference" -> {
                        val action = actionRegistry.getAction(ActionRegistry.ACTION_MANAGE_PREFERENCE)
                        val res = action?.execute(validatedArgs, actionEngines)
                        val success = res?.success ?: false
                        val msg = res?.message ?: "Could not update preference."
                        actionRegistry.recordPreExecutedAction(ActionRegistry.ACTION_MANAGE_PREFERENCE, validatedArgs, msg, success)
                        ToolExecutionFeedback(success, msg, ActionRegistry.ACTION_MANAGE_PREFERENCE, validatedArgs)
                    }
                    "play_music" -> {
                        val query = validatedArgs["query"].orEmpty()
                        val (success, msg) = phoneControl.playMusic(query)
                        contextManager.recordMusicQuery(query)
                        val params = mapOf("query" to query)
                        actionRegistry.recordPreExecutedAction(ActionRegistry.ACTION_PLAY_MUSIC, params, msg, success)
                        ToolExecutionFeedback(success, msg, ActionRegistry.ACTION_PLAY_MUSIC, params)
                    }
                    "media_control" -> {
                        val cmd = validatedArgs["command"].orEmpty()
                        val (success, msg) = phoneControl.controlMediaPlayback(cmd)
                        val params = mapOf("command" to cmd)
                        actionRegistry.recordPreExecutedAction(ActionRegistry.ACTION_MEDIA_CONTROL, params, msg, success)
                        ToolExecutionFeedback(success, msg, ActionRegistry.ACTION_MEDIA_CONTROL, params)
                    }
                    "find_contact" -> {
                        val query = validatedArgs["query"].orEmpty()
                        val (success, msg) = phoneControl.findContactsMatching(query)
                        contextManager.recordContactReferenced(query)
                        val params = mapOf("query" to query)
                        actionRegistry.recordPreExecutedAction(ActionRegistry.ACTION_FIND_CONTACT, params, msg, success)
                        ToolExecutionFeedback(success, msg, ActionRegistry.ACTION_FIND_CONTACT, params)
                    }
                    else -> {
                        ToolExecutionFeedback(
                            success = false,
                            summary = "Blocked disallowed tool call: $name",
                            actionId = "TOOL_BLOCKED"
                        )
                    }
                }
            }
        }
    }

    private fun handlePendingConfirmation(response: String, action: PendingConfirmationAction) {
        val clean = response.lowercase().trim()
        val isConfirmed = clean.contains("yes") || clean.contains("send") || clean.contains("confirm") ||
            clean.contains("haan") || clean.contains("bhej do") || clean.contains("ok") || clean.contains("theek hai") ||
            clean.contains("kar do") || clean.contains("call karo") || clean.contains("approve") || clean.contains("save")
        val isCancelled = clean.contains("no") || clean.contains("cancel") || clean.contains("nahi") ||
            clean.contains("mat bhejo") || clean.contains("reject") || clean.contains("ruk jao")

        val reqId = currentActionRequestId
        pendingAction = null
        currentActionRequestId = null
        _assistantStatus.value = _assistantStatus.value.copy(pendingAction = null)

        scope.launch(Dispatchers.Main) {
            if (isConfirmed) {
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

                when (action) {
                    is PendingConfirmationAction.SendWhatsAppMessage -> {
                        val draft = WhatsAppMessageDraft(action.recipientOrGroup, action.message)
                        val (success, reply) = whatsAppController.sendConfirmedMessage(draft)
                        val msg = if (success) "Opened WhatsApp with your approved draft for ${draft.recipient}. Tap send to dispatch." else reply
                        speakAndDisplayResponse(msg, "WHATSAPP_SENT")
                    }
                    is PendingConfirmationAction.SendSms -> {
                        val (_, reply) = phoneControl.sendSms(action.recipientOrNumber, action.message)
                        speakAndDisplayResponse(reply, "SMS_SENT")
                    }
                    is PendingConfirmationAction.CallContact -> {
                        val (_, reply) = phoneControl.makeCall(action.phoneNumber ?: action.contactName)
                        speakAndDisplayResponse(reply, "CALL_PLACED")
                    }
                    is PendingConfirmationAction.SaveMemory -> {
                        memoryRepository.saveMemory(action.category, action.title, action.content)
                        speakAndDisplayResponse("Saved to encrypted memory: \"${action.content}\".", "MEMORY_SAVED")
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
                if (reqId != null) actionRegistry.cancelAction(reqId)
                speakAndDisplayResponse("Action cancelled.", "CANCELLED")
            } else {
                if (reqId != null) actionRegistry.cancelAction(reqId)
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
            is PendingConfirmationAction.SaveMemory ->
                PendingConfirmationAction.SaveMemory(current.category, newRecipient.trim(), newMessage.trim())
            else -> current
        }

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

    private fun speakAndDisplayResponse(
        responseText: String,
        actionType: String,
        searchResultsJson: String? = null
    ) {
        scope.launch(Dispatchers.Main) {
            val settings = preferencesRepository.settingsFlow.first()
            if (settings.conversationMemoryEnabled) {
                chatRepository.addMessage(
                    sender = "NEXOR",
                    message = responseText,
                    isVoice = true,
                    intentAction = actionType,
                    searchResultsJson = searchResultsJson
                )
            }

            if (!settings.spokenResponseEnabled) {
                _assistantStatus.value = _assistantStatus.value.copy(
                    visualState = AssistantVisualState.IDLE,
                    isTtsSpeaking = false,
                    isTtsPaused = false,
                    ttsPlaybackState = "IDLE",
                    currentSpokenText = responseText,
                    statusMessage = "Ready • Say \"Hey NR\" or tap mic"
                )
                resumeWakeWordListening()
                return@launch
            }

            speechRecognizer?.stopListening()
            pauseWakeWordListening()
            speakTextWithRouting(
                text = responseText,
                settings = settings,
                statusLabel = "Speaking…"
            )
        }
    }

    private fun resolveSttLanguage(settings: NexorSettings): String {
        return when (settings.preferredResponseLanguage.trim()) {
            "bn-IN" -> "bn-IN"
            "hi-IN" -> "hi-IN"
            "en-US" -> "en-US"
            else -> settings.ttsLanguage.ifBlank { "en-IN" }
        }
    }

    private fun resolveSpeechLanguage(text: String, preferredLang: String, defaultTtsLang: String): String {
        if (text.any { it in '\u0980'..'\u09FF' } || preferredLang.equals("bn-IN", ignoreCase = true)) {
            return "bn-IN"
        }
        if (text.any { it in '\u0900'..'\u097F' } || preferredLang.equals("hi-IN", ignoreCase = true)) {
            return "hi-IN"
        }
        return defaultTtsLang.ifBlank { "en-IN" }
    }

    private fun speakTextWithRouting(
        text: String,
        settings: NexorSettings,
        statusLabel: String
    ) {
        elevenLabsTts.stop()
        sarvamTts.stop()
        ttsManager?.stop()

        val speechLang = resolveSpeechLanguage(text, settings.preferredResponseLanguage, settings.ttsLanguage)
        val provider = settings.ttsProvider.uppercase(Locale.ROOT)

        if (provider == "ELEVENLABS") {
            val (langSupported, reason) = elevenLabsTts.validateLanguageSupport(
                languageCode = speechLang,
                text = text,
                modelId = settings.elevenLabsModelId
            )
            if (!langSupported) {
                Log.i(TAG, "Skipping ElevenLabs for $speechLang: $reason")
                speakViaSarvamThenAndroid(
                    text = text,
                    settings = settings,
                    speechLang = speechLang,
                    statusLabel = statusLabel,
                    priorError = reason
                )
                return
            }

            _assistantStatus.value = _assistantStatus.value.copy(
                visualState = AssistantVisualState.SPEAKING,
                isTtsSpeaking = true,
                isTtsPaused = false,
                ttsPlaybackState = "BUFFERING",
                activeTtsProvider = "ELEVENLABS",
                lastTtsError = null,
                currentSpokenText = text,
                statusMessage = "Streaming ElevenLabs voice…"
            )

            elevenLabsTts.speakStreaming(
                scope = scope,
                backendUrl = settings.elevenLabsBackendUrl,
                text = text,
                voiceId = settings.elevenLabsVoiceId,
                modelId = settings.elevenLabsModelId,
                speechRate = settings.speechRate,
                onStateChanged = { state ->
                    when (state) {
                        ElevenLabsTtsEngine.PlaybackState.STREAMING_BUFFERING -> {
                            _assistantStatus.value = _assistantStatus.value.copy(
                                visualState = AssistantVisualState.SPEAKING,
                                isTtsSpeaking = true,
                                isTtsPaused = false,
                                ttsPlaybackState = "BUFFERING"
                            )
                        }
                        ElevenLabsTtsEngine.PlaybackState.PLAYING -> {
                            _assistantStatus.value = _assistantStatus.value.copy(
                                visualState = AssistantVisualState.SPEAKING,
                                isTtsSpeaking = true,
                                isTtsPaused = false,
                                ttsPlaybackState = "PLAYING",
                                statusMessage = statusLabel
                            )
                        }
                        ElevenLabsTtsEngine.PlaybackState.PAUSED -> {
                            _assistantStatus.value = _assistantStatus.value.copy(
                                visualState = AssistantVisualState.IDLE,
                                isTtsSpeaking = false,
                                isTtsPaused = true,
                                ttsPlaybackState = "PAUSED",
                                statusMessage = "Speech paused • Tap Play to resume"
                            )
                        }
                        ElevenLabsTtsEngine.PlaybackState.IDLE -> {
                            _assistantStatus.value = _assistantStatus.value.copy(
                                isTtsPaused = false,
                                ttsPlaybackState = "IDLE"
                            )
                        }
                        ElevenLabsTtsEngine.PlaybackState.ERROR -> {
                            _assistantStatus.value = _assistantStatus.value.copy(
                                isTtsPaused = false,
                                ttsPlaybackState = "ERROR"
                            )
                        }
                    }
                },
                onStart = {
                    _assistantStatus.value = _assistantStatus.value.copy(
                        visualState = AssistantVisualState.SPEAKING,
                        isTtsSpeaking = true,
                        isTtsPaused = false,
                        ttsPlaybackState = "PLAYING",
                        statusMessage = statusLabel
                    )
                },
                onDone = {
                    handleSpeakingFinished()
                },
                onError = { err ->
                    Log.w(TAG, "ElevenLabs TTS failed, falling back to Sarvam/Android: $err")
                    val stillExpectingSpeech = _assistantStatus.value.visualState == AssistantVisualState.SPEAKING ||
                        _assistantStatus.value.ttsPlaybackState in listOf("BUFFERING", "PLAYING", "ERROR")
                    if (!stillExpectingSpeech) return@speakStreaming

                    speakViaSarvamThenAndroid(
                        text = text,
                        settings = settings,
                        speechLang = speechLang,
                        statusLabel = statusLabel,
                        priorError = err
                    )
                }
            )
        } else if (provider == "SARVAM_TTS") {
            speakViaSarvamThenAndroid(
                text = text,
                settings = settings,
                speechLang = speechLang,
                statusLabel = statusLabel,
                priorError = null
            )
        } else {
            speakViaAndroidTts(
                text = text,
                settings = settings,
                speechLang = speechLang,
                statusLabel = statusLabel,
                priorError = null
            )
        }
    }

    private fun speakViaSarvamThenAndroid(
        text: String,
        settings: NexorSettings,
        speechLang: String,
        statusLabel: String,
        priorError: String?
    ) {
        val sarvamProxyBase = multiProviderAiEngine.resolveSarvamProxyUrl(settings)
        val hasSarvamProxy = sarvamTts.resolveProxyTtsUrl(sarvamProxyBase) != null
        val hasDirectKey = settings.sarvamApiKey.isNotBlank()

        if (!hasSarvamProxy && !hasDirectKey) {
            speakViaAndroidTts(
                text = text,
                settings = settings,
                speechLang = speechLang,
                statusLabel = "Fallback voice active",
                priorError = priorError ?: "Sarvam TTS backend or key not configured."
            )
            return
        }

        _assistantStatus.value = _assistantStatus.value.copy(
            visualState = AssistantVisualState.SPEAKING,
            isTtsSpeaking = true,
            isTtsPaused = false,
            ttsPlaybackState = "BUFFERING",
            activeTtsProvider = "SARVAM_TTS",
            lastTtsError = priorError,
            currentSpokenText = text,
            statusMessage = "Speaking via Sarvam AI ($speechLang)…"
        )

        sarvamTts.speak(
            scope = scope,
            backendUrl = sarvamProxyBase,
            directApiKey = settings.sarvamApiKey,
            text = text,
            languageCode = speechLang,
            speechRate = settings.speechRate,
            onStart = {
                _assistantStatus.value = _assistantStatus.value.copy(
                    visualState = AssistantVisualState.SPEAKING,
                    isTtsSpeaking = true,
                    isTtsPaused = false,
                    ttsPlaybackState = "PLAYING",
                    statusMessage = statusLabel
                )
            },
            onDone = {
                handleSpeakingFinished()
            },
            onError = { sarvamErr ->
                Log.w(TAG, "Sarvam TTS fallback to Android TTS: $sarvamErr")
                val stillExpecting = _assistantStatus.value.visualState == AssistantVisualState.SPEAKING ||
                    _assistantStatus.value.ttsPlaybackState in listOf("BUFFERING", "PLAYING", "ERROR")
                if (!stillExpecting) return@speak

                speakViaAndroidTts(
                    text = text,
                    settings = settings,
                    speechLang = speechLang,
                    statusLabel = "Fallback voice active",
                    priorError = priorError ?: sarvamErr
                )
            }
        )
    }

    private fun speakViaAndroidTts(
        text: String,
        settings: NexorSettings,
        speechLang: String,
        statusLabel: String,
        priorError: String?
    ) {
        _assistantStatus.value = _assistantStatus.value.copy(
            visualState = AssistantVisualState.SPEAKING,
            isTtsSpeaking = true,
            isTtsPaused = false,
            ttsPlaybackState = "PLAYING",
            activeTtsProvider = "ANDROID_TTS",
            lastTtsError = priorError,
            currentSpokenText = text,
            statusMessage = statusLabel
        )

        val localTts = ttsManager
        if (localTts != null) {
            localTts.speak(
                text = text,
                speechRate = settings.speechRate,
                speechPitch = settings.speechPitch,
                languageCode = speechLang,
                voiceName = settings.ttsVoiceName.ifBlank { null },
                sentencePauseMs = settings.sentencePauseMs,
                onStart = {
                    _assistantStatus.value = _assistantStatus.value.copy(
                        visualState = AssistantVisualState.SPEAKING,
                        isTtsSpeaking = true,
                        isTtsPaused = false,
                        ttsPlaybackState = "PLAYING"
                    )
                },
                onDone = {
                    handleSpeakingFinished()
                }
            )
        } else {
            _assistantStatus.value = _assistantStatus.value.copy(
                visualState = AssistantVisualState.IDLE,
                isTtsSpeaking = false,
                isTtsPaused = false,
                ttsPlaybackState = "ERROR",
                statusMessage = priorError ?: "TTS unavailable"
            )
        }
    }

    private fun handleSpeakingFinished() {
        waitingTransitionJob?.cancel()
        waitingTransitionJob = scope.launch(Dispatchers.Main) {
            val settings = preferencesRepository.settingsFlow.first()

            _assistantStatus.value = _assistantStatus.value.copy(
                visualState = AssistantVisualState.WAITING,
                isTtsSpeaking = false,
                isTtsPaused = false,
                ttsPlaybackState = "IDLE",
                isMicActive = false,
                statusMessage = if (settings.continuousConversationEnabled) "Waiting for speech…" else "Ready"
            )

            if (settings.continuousConversationEnabled && !settings.emergencyMicMute) {
                delay(550)
                if (_assistantStatus.value.visualState == AssistantVisualState.WAITING && !settings.emergencyMicMute) {
                    pendingWakeWordVerification = false
                    val newSession = nextSessionId()
                    _assistantStatus.value = _assistantStatus.value.copy(
                        visualState = AssistantVisualState.LISTENING,
                        isMicActive = true,
                        statusMessage = "Listening…",
                        currentSessionId = newSession
                    )
                    speechRecognizer?.startListening(newSession, resolveSttLanguage(settings))
                }
            } else {
                _assistantStatus.value = _assistantStatus.value.copy(
                    visualState = AssistantVisualState.IDLE,
                    isMicActive = false,
                    statusMessage = "Ready • Say \"Hey NR\" or tap mic"
                )
                resumeWakeWordListening()
            }
        }
    }

    fun onAudioPermissionGranted() {
        _assistantStatus.value = _assistantStatus.value.copy(
            hardwareEchoCancellationSupported = wakeWordDetector?.isEchoCancellationSupported ?: false,
            hardwareNoiseSuppressionSupported = wakeWordDetector?.isNoiseSuppressionSupported ?: false
        )
        resumeWakeWordListening()
    }

    fun pauseWakeWordForEnrollment() {
        isEnrollingVoice = true
        pauseWakeWordListening()
    }

    fun resumeWakeWordAfterEnrollment() {
        isEnrollingVoice = false
        resumeWakeWordListening()
    }

    private fun startWakeWordListening(sensitivity: Float) {
        scope.launch {
            if (!hasRecordAudioPermission() || isEnrollingVoice) return@launch
            val settings = preferencesRepository.settingsFlow.first()
            if (!settings.emergencyMicMute && settings.wakeWordEnabled) {
                if (isAnyTtsSpeaking() || _assistantStatus.value.visualState == AssistantVisualState.SPEAKING) {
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
            if (!hasRecordAudioPermission() || isEnrollingVoice) return@launch
            val settings = preferencesRepository.settingsFlow.first()
            if (!settings.emergencyMicMute && settings.wakeWordEnabled) {
                if (isAnyTtsSpeaking() || _assistantStatus.value.visualState == AssistantVisualState.SPEAKING) {
                    return@launch
                }
                wakeWordDetector?.startListening(scope, settings.wakeWordSensitivity)
            }
        }
    }

    fun shutdown() {
        activeCommandJob?.cancel()
        waitingTransitionJob?.cancel()
        speechRecognizer?.destroy()
        wakeWordDetector?.stopListening()
        elevenLabsTts.stop()
        sarvamTts.stop()
        ttsManager?.shutdown()
        isInitialized = false
    }
}
