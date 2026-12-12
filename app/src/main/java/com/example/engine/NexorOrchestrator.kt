package com.example.engine

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.alarm.NaturalTimeParser
import com.example.alarm.NexorAlarmScheduler
import com.example.alarm.TimeParseResult
import com.example.data.model.AssistantStatus
import com.example.data.model.AssistantVisualState
import com.example.data.model.LatencyMetrics
import com.example.data.model.PendingConfirmationAction
import com.example.data.repository.AlarmReminderRepository
import com.example.data.repository.ChatRepository
import com.example.data.repository.MemoryRepository
import com.example.data.repository.NexorPreferencesRepository
import com.example.data.repository.NoteRepository
import com.example.data.repository.NotificationRepository
import com.example.data.repository.PrivacyAuditRepository
import com.example.data.repository.VoiceAuthRepository
import com.example.engine.ai.ClarificationDecision
import com.example.engine.ai.ConversationContextManager
import com.example.engine.ai.EmotionEngine
import com.example.engine.ai.EmotionResult
import com.example.engine.ai.FastResponseEngine
import com.example.engine.ai.GeminiToolExecutor
import com.example.engine.ai.IntentPlannerEngine
import com.example.engine.ai.LiteRtLmEngine
import com.example.engine.ai.LocalIntentFallbackEngine
import com.example.engine.ai.MultiProviderAiEngine
import com.example.engine.ai.NexorEmotion
import com.example.engine.ai.PendingClarification
import com.example.engine.ai.PlannerDecision
import com.example.engine.ai.ToolExecutionFeedback
import com.example.data.model.ProactivePromptItem
import com.example.engine.adapter.CapabilityCatalog
import com.example.engine.companion.EmotionalMentorEngine
import com.example.engine.companion.ProactiveCompanionEngine
import com.example.engine.control.NotificationAssistantEngine
import com.example.engine.control.PhoneControlEngine
import com.example.engine.control.WhatsAppController
import com.example.engine.control.WhatsAppMessageDraft
import com.example.engine.control.WhatsAppNotificationCache
import com.example.engine.control.WhatsAppReplyAssistant
import com.example.engine.control.WhatsAppReplyTone
import com.example.engine.control.action.ActionEngines
import com.example.engine.control.action.ActionRegistry
import com.example.engine.search.InternetSearchEngine
import com.example.engine.search.SearchResultItem
import com.example.engine.task.ApprovalEngine
import com.example.engine.task.CapabilityRegistry
import com.example.engine.task.TaskApprovalPolicy
import com.example.engine.task.TaskExecutionContext
import com.example.engine.task.TaskExecutionState
import com.example.engine.task.TaskExecutor
import com.example.engine.task.TaskHistoryRepository
import com.example.engine.task.TaskPlan
import com.example.engine.task.TaskProgress
import com.example.engine.task.TaskResult
import com.example.engine.task.TaskStep
import com.example.data.repository.NexorSettings
import com.example.engine.voice.AudioFeatures
import com.example.engine.voice.ElevenLabsTtsEngine
import com.example.engine.voice.SarvamTtsEngine
import com.example.engine.voice.SpeakerVerifier
import com.example.engine.voice.SpeechRecognitionManager
import com.example.engine.voice.TextToSpeechManager
import com.example.engine.voice.WakeWordDetector
import com.example.engine.voice.WakeWordDiagnostics
import com.example.media.MusicPlayerController
import com.example.media.YouTubeIframeController
import com.example.security.NexorCryptoManager
import com.example.security.ScreenControlManager
import com.example.telecom.CallManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
    private val privacyAuditRepository: PrivacyAuditRepository? = null,
    private val taskHistoryRepository: TaskHistoryRepository? = null,
    private val callManager: CallManager? = null,
    private val musicPlayerController: MusicPlayerController? = null,
    private val alarmReminderRepository: AlarmReminderRepository? = null,
    private val nexorAlarmScheduler: NexorAlarmScheduler? = null,
    private val youTubeIframeController: YouTubeIframeController? = null,
    private val screenControlManager: ScreenControlManager? = null,
    val priorityInterruptionEngine: PriorityInterruptionEngine = PriorityInterruptionEngine()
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
    val capabilityRegistry: CapabilityRegistry by lazy {
        CapabilityCatalog.buildDefaultRegistry(
            context = context,
            phoneControl = phoneControl,
            whatsAppController = whatsAppController,
            noteRepository = noteRepository,
            memoryRepository = memoryRepository,
            notificationRepository = notificationRepository,
            internetSearchEngine = internetSearchEngine,
            preferencesRepository = preferencesRepository,
            callManager = callManager,
            musicPlayerController = musicPlayerController,
            alarmReminderRepository = alarmReminderRepository,
            nexorAlarmScheduler = nexorAlarmScheduler,
            youTubeIframeController = youTubeIframeController,
            screenControlManager = screenControlManager
        )
    }
    val approvalEngine = ApprovalEngine()
    val taskExecutor: TaskExecutor by lazy {
        TaskExecutor(
            androidContext = context,
            registry = capabilityRegistry,
            approvalEngine = approvalEngine,
            historyRepository = taskHistoryRepository
        )
    }
    val intentPlanner: IntentPlannerEngine by lazy {
        IntentPlannerEngine(capabilityRegistry)
    }
    val taskProgress: StateFlow<TaskProgress?>
        get() = taskExecutor.progress

    val contextManager = ConversationContextManager()
    val proactiveEngine = ProactiveCompanionEngine()
    val emotionalMentorEngine = EmotionalMentorEngine()
    val fastResponseEngine = FastResponseEngine()
    val emotionEngine = EmotionEngine()
    private val cryptoManager = NexorCryptoManager()
    private val recentUserUtterances = ArrayDeque<String>()
    @Volatile
    private var lastUserInteractionMs: Long = 0L

    @Volatile
    private var latestSettings: NexorSettings? = null

    private suspend fun getSettingsFast(): NexorSettings =
        latestSettings ?: preferencesRepository.settingsFlow.first().also { latestSettings = it }

    private fun totalTtsCacheHits(): Int = elevenLabsTts.cacheHits + sarvamTts.cacheHits

    private val _currentEmotion = MutableStateFlow(NexorEmotion.NEUTRAL)
    val currentEmotion: StateFlow<NexorEmotion> = _currentEmotion.asStateFlow()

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

    @Volatile
    private var isInCallMode: Boolean = false

    @Volatile
    private var receptionistListenIntercept: ((String) -> Unit)? = null

    @Volatile
    private var pendingBusyModeOffer: Boolean = false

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
                val intercept = receptionistListenIntercept
                if (intercept != null) {
                    receptionistListenIntercept = null
                    _assistantStatus.value = _assistantStatus.value.copy(
                        visualState = AssistantVisualState.IDLE,
                        isMicActive = false,
                        statusMessage = "Call turn captured"
                    )
                    intercept(text)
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
                val intercept = receptionistListenIntercept
                if (intercept != null) {
                    receptionistListenIntercept = null
                    _assistantStatus.value = _assistantStatus.value.copy(
                        visualState = AssistantVisualState.IDLE,
                        isMicActive = false
                    )
                    intercept("")
                    return@SpeechRecognitionManager
                }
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
                latestSettings = settings
                approvalEngine.updatePolicy(
                    TaskApprovalPolicy(
                        askBeforeAnsweringCalls = settings.askBeforeAnsweringCalls,
                        askBeforeSendingMessages = true,
                        askBeforeMakingCalls = settings.askBeforeMakingCalls,
                        confirmMediumRiskSettings = settings.confirmMediumRiskSettings,
                        confirmCalendarWrites = settings.confirmCalendarWrites,
                        allowAccessibilityUiActions = settings.allowAccessibilityUiActions
                    )
                )
                wakeWordDetector?.setMuted(settings.emergencyMicMute)
                wakeWordDetector?.updateSensitivity(settings.wakeWordSensitivity)
                if (settings.wakeWordCalibrationCsv.isNotBlank()) {
                    wakeWordDetector?.applyCalibrationCsv(settings.wakeWordCalibrationCsv)
                }
                if (settings.emergencyMicMute) {
                    stopAllAudioProcessing()
                } else if (settings.wakeWordEnabled && !settings.emergencyMicMute) {
                    startWakeWordListening(settings.wakeWordSensitivity)
                } else {
                    wakeWordDetector?.stopListening()
                }
            }
        }

        scope.launch {
            taskExecutor.progress.collect { progress ->
                _assistantStatus.value = _assistantStatus.value.copy(activeTaskProgress = progress)
            }
        }

        scope.launch(Dispatchers.IO) {
            val existing = liteRtLmEngine?.findExistingModelFile()
            if (existing != null && liteRtLmEngine?.currentState == LiteRtLmEngine.State.UNINITIALIZED) {
                liteRtLmEngine.initialize(existing)
            }
        }

        // Module 4: Pause WakeWordDetector cleanly when Telecom/VoIP calls are active
        scope.launch {
            callManager?.uiState?.collect { callUi ->
                val inCall = callUi.primaryCall != null || callUi.calls.isNotEmpty()
                val wasInCall = isInCallMode
                isInCallMode = inCall
                if (inCall && !wasInCall) {
                    waitingTransitionJob?.cancel()
                    pauseWakeWordListening()
                    speechRecognizer?.stopListening()
                    _assistantStatus.value = _assistantStatus.value.copy(
                        visualState = AssistantVisualState.IDLE,
                        isMicActive = false,
                        statusMessage = "Call active • Wake-word paused"
                    )
                } else if (!inCall && wasInCall) {
                    resumeWakeWordListening()
                }
            }
        }

        // Module 1: Real-time Notification Voice Announcement Flow + Priority Engine arbitration
        scope.launch {
            NotificationAssistantEngine.incomingEvents.collect { event ->
                val settings = getSettingsFast()
                val decision = NotificationAssistantEngine.evaluateAnnouncementPolicy(context, event, settings)
                if (!decision.shouldAnnounce) return@collect
                if (priorityInterruptionEngine.hasHigherOrEqualActive(PriorityTier.EXPLICIT_BOSS_COMMAND)) {
                    return@collect
                }
                if (isInCallMode || isAnyTtsSpeaking() ||
                    _assistantStatus.value.visualState == AssistantVisualState.LISTENING ||
                    _assistantStatus.value.visualState == AssistantVisualState.SPEAKING
                ) {
                    return@collect
                }
                val wasMusicPlaying = musicPlayerController?.uiState?.value?.isPlaying == true
                if (wasMusicPlaying) {
                    priorityInterruptionEngine.acquire("music_player", PriorityTier.MUSIC_ENTERTAINMENT, "Music playback")
                }
                val action = priorityInterruptionEngine.acquire(
                    "notif_announce",
                    PriorityTier.IMPORTANT_NOTIFICATION,
                    "Incoming ${event.appName} message from ${event.sender}"
                )
                if (action == InterruptionAction.DUCK_OR_PAUSE_MUSIC) {
                    musicPlayerController?.controlPlayback("PAUSE")
                }
                contextManager.recordWhatsAppThread(
                    sender = event.sender,
                    incomingContext = "${event.appName}: ${event.messageText}"
                )
                speakAndDisplayResponse(decision.announcementText, "NOTIFICATION_ANNOUNCE")
                val shouldResumeMusic = priorityInterruptionEngine.release("notif_announce")
                if (shouldResumeMusic && wasMusicPlaying) {
                    musicPlayerController?.controlPlayback("RESUME")
                }
            }
        }
    }

    private fun handleWakeWordTrigger(phrase: String, features: AudioFeatures) {
        scope.launch(Dispatchers.Main) {
            if (!hasRecordAudioPermission()) return@launch
            val settings = getSettingsFast()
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
            wakeWordDetector?.stopListeningAndAwaitRelease()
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

            val settings = getSettingsFast()
            if (settings.emergencyMicMute) return@launch

            waitingTransitionJob?.cancel()
            wakeWordDetector?.stopListeningAndAwaitRelease()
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

    /**
     * One-shot SpeechRecognizer turn dedicated to CallReceptionistController for two-way VoIP turns.
     */
    fun listenOnceForReceptionist(onResult: (String) -> Unit) {
        scope.launch(Dispatchers.Main) {
            if (!hasRecordAudioPermission()) {
                onResult("")
                return@launch
            }
            val settings = getSettingsFast()
            if (settings.emergencyMicMute) {
                onResult("")
                return@launch
            }
            waitingTransitionJob?.cancel()
            wakeWordDetector?.stopListeningAndAwaitRelease()
            ttsManager?.stop()
            elevenLabsTts.stop()
            sarvamTts.stop()
            pendingWakeWordVerification = false
            receptionistListenIntercept = onResult
            val newSession = nextSessionId()
            _assistantStatus.value = _assistantStatus.value.copy(
                visualState = AssistantVisualState.LISTENING,
                isMicActive = true,
                isTtsSpeaking = false,
                isTtsPaused = false,
                ttsPlaybackState = "IDLE",
                statusMessage = "Listening for caller response…",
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
            val settings = getSettingsFast()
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
                    val settings = getSettingsFast()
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

        activeCommandJob = scope.launch(Dispatchers.Default) {
            val turnStartTime = System.currentTimeMillis()
            val sttLatencyMs = if (isVoice) (speechRecognizer?.lastSttLatencyMs ?: 0L) else 0L
            val settings = getSettingsFast()

            // Parallel emotion detection — runs concurrently while planner/AI resolves response
            val emotionDeferred = async(Dispatchers.Default) {
                emotionEngine.analyze(cleanCommand)
            }

            _assistantStatus.value = _assistantStatus.value.copy(
                visualState = AssistantVisualState.PROCESSING,
                isMicActive = false,
                lastRecognizedText = cleanCommand,
                streamingText = "",
                lastAiError = null,
                statusMessage = "Processing \"$cleanCommand\"…"
            )

            if (settings.conversationMemoryEnabled) {
                scope.launch(Dispatchers.IO) {
                    try {
                        chatRepository.addMessage(sender = "USER", message = cleanCommand, isVoice = isVoice)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "Skipped async user chat persistence: ${e.message}")
                    }
                }
            }

            lastUserInteractionMs = System.currentTimeMillis()
            if (recentUserUtterances.size >= 6) recentUserUtterances.removeFirst()
            recentUserUtterances.addLast(cleanCommand)

            val emotionalAssessment = emotionalMentorEngine.assessEmotionalCues(
                recentUserTurns = recentUserUtterances.dropLast(1),
                currentInput = cleanCommand,
                settings = settings
            )
            _assistantStatus.value = _assistantStatus.value.copy(
                mentorMoodHint = emotionalAssessment.tentativeObservation
            )

            // 0. Check for active proactive topic follow-up ("Why?", "Yes tell me", etc.)
            val proactiveFollowUp = proactiveEngine.getFollowUpForUserReply(cleanCommand)
            if (proactiveFollowUp != null) {
                val em = emotionDeferred.await()
                _currentEmotion.value = em.emotion
                _assistantStatus.value = _assistantStatus.value.copy(proactivePrompt = null)
                speakAndDisplayResponse(proactiveFollowUp, "PROACTIVE_FOLLOWUP", emotionResult = em)
                return@launch
            }

            // 1. Check for Pending Confirmation Action (supports tone tweak or "just show me")
            val pending = pendingAction
            if (pending != null) {
                handlePendingConfirmation(cleanCommand, pending)
                return@launch
            }

            // 1b. Check for Pending Clarification (WhatsApp read/photo, music style, or multi-contact disambiguation)
            val pendingClarif = contextManager.pendingClarification
            if (pendingClarif != null && handlePendingClarification(cleanCommand, pendingClarif, settings)) {
                return@launch
            }

            // 1b-2. Check multi-turn WhatsApp tone adjustment or show-draft-only on active WhatsApp draft
            val handledToneShift = handleWhatsAppDraftRefinementIfApplicable(cleanCommand, settings)
            if (handledToneShift) {
                return@launch
            }

            // 1b-3. Contextual Real-Time Notification Voice Actions & Multi-turn "I'm busy" workflow
            if (handleNotificationVoiceOrBusyFlow(cleanCommand, settings)) {
                return@launch
            }

            // 1c. Resolve short-term contextual references ("that app", "call him", "reply to him")
            var resolvedCommand = contextManager.resolveReferences(cleanCommand)
            val lowerResolved = resolvedCommand.lowercase(Locale.ROOT)
            val lastMusic = contextManager.lastMusicQuery
            if (!lastMusic.isNullOrBlank() &&
                (lowerResolved == "play that song" || lowerResolved == "play that song again" ||
                    lowerResolved == "play the same song" || lowerResolved == "play it again")
            ) {
                resolvedCommand = "play $lastMusic"
            }

            // 1d. Fast Response Engine (<5ms zero-network conversational path for everyday greetings/acks)
            val fastReply = fastResponseEngine.tryGenerateFastReply(resolvedCommand, settings)
            if (fastReply != null) {
                val analyzed = emotionDeferred.await()
                val effectiveEmotion = if (analyzed.emotion != NexorEmotion.NEUTRAL) analyzed else analyzed.copy(
                    emotion = fastReply.emotion,
                    facialExpression = fastReply.emotion.name
                )
                _currentEmotion.value = effectiveEmotion.emotion
                val latency = (System.currentTimeMillis() - turnStartTime).coerceAtLeast(1L)
                _assistantStatus.value = _assistantStatus.value.copy(
                    lastInferenceLatencyMs = latency,
                    lastActionId = fastReply.category,
                    lastActionStatus = "FAST_PATH",
                    latencyMetrics = LatencyMetrics(
                        sttLatencyMs = sttLatencyMs,
                        aiFirstTokenLatencyMs = latency,
                        aiTotalLatencyMs = latency,
                        ttsFirstAudioLatencyMs = _assistantStatus.value.latencyMetrics.ttsFirstAudioLatencyMs,
                        ttsTotalLatencyMs = _assistantStatus.value.latencyMetrics.ttsTotalLatencyMs,
                        endToEndLatencyMs = latency,
                        lastResponseRoute = fastReply.category,
                        cachedTtsHits = totalTtsCacheHits()
                    )
                )
                speakAndDisplayResponse(
                    responseText = fastReply.text,
                    actionType = fastReply.category,
                    emotionResult = effectiveEmotion,
                    turnStartTimeMs = turnStartTime,
                    sttLatencyMs = sttLatencyMs,
                    aiFirstTokenMs = latency,
                    aiTotalMs = latency,
                    responseRoute = fastReply.category
                )
                return@launch
            }

            // 2. Universal Multilingual Intent Planner -> TaskExecutor + Fallback to LocalIntentFallbackEngine
            val startTime = System.currentTimeMillis()
            val memories = memoryRepository.getMemoriesSnapshot()
            when (val plannerDecision = intentPlanner.planOffline(resolvedCommand, memories)) {
                is PlannerDecision.ClarificationNeeded -> {
                    val tag = plannerDecision.request.targetStepId.orEmpty()
                    if (tag.startsWith("ALARM::") || tag.startsWith("REMINDER::")) {
                        val kind = tag.substringBefore("::")
                        val title = tag.substringAfter("::")
                        contextManager.setClarification(
                            PendingClarification.AlarmOrReminderTime(
                                kind = kind,
                                title = title,
                                originalUtterance = cleanCommand,
                                slotName = plannerDecision.request.slotName
                            )
                        )
                    }
                    val latency = System.currentTimeMillis() - startTime
                    val em = emotionDeferred.await()
                    _currentEmotion.value = em.emotion
                    _assistantStatus.value = _assistantStatus.value.copy(
                        lastInferenceLatencyMs = latency,
                        lastActionId = "TASK_CLARIFICATION",
                        lastActionStatus = "AWAITING_CLARIFICATION"
                    )
                    speakAndDisplayResponse(
                        plannerDecision.speechResponse,
                        "TASK_CLARIFICATION",
                        emotionResult = em,
                        turnStartTimeMs = turnStartTime,
                        sttLatencyMs = sttLatencyMs,
                        aiFirstTokenMs = latency,
                        aiTotalMs = latency,
                        responseRoute = "OFFLINE_PLANNER"
                    )
                    return@launch
                }
                is PlannerDecision.PlanReady -> {
                    val em = emotionDeferred.await()
                    _currentEmotion.value = em.emotion
                    executePlanAndPublish(
                        plan = plannerDecision.plan,
                        settings = settings,
                        startTime = startTime
                    )
                    return@launch
                }
                PlannerDecision.NotHandledOffline -> Unit
            }

            val preferredTone = WhatsAppReplyTone.fromString(settings.preferredWhatsappReplyTone)
            val localResult = localIntentEngine.processIntent(
                rawPrompt = resolvedCommand,
                personalMemories = memories,
                defaultReplyTone = preferredTone,
                activeWhatsAppSender = contextManager.lastWhatsAppSender
            )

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

                val em = emotionDeferred.await()
                _currentEmotion.value = em.emotion
                speakAndDisplayResponse(
                    responseText = localResult.speechResponse,
                    actionType = localResult.actionType,
                    searchResultsJson = localResult.searchResultsJson,
                    emotionResult = em,
                    turnStartTimeMs = turnStartTime,
                    sttLatencyMs = sttLatencyMs,
                    aiFirstTokenMs = latency,
                    aiTotalMs = latency,
                    responseRoute = "LOCAL_INTENT"
                )
                return@launch
            }

            // 2b. Idle Curiosity / Explicit Companion Initiation ("Nothing, just sitting", "Surprise me", "Ask me something")
            if (isIdleOrProactiveCuriosityRequest(lowerResolved)) {
                val em = emotionDeferred.await()
                _currentEmotion.value = em.emotion
                val item = proactiveEngine.generateNextPrompt(settings, preferIdleCuriosity = true)
                _assistantStatus.value = _assistantStatus.value.copy(
                    proactivePrompt = item,
                    lastActionId = "PROACTIVE_COMPANION",
                    lastActionStatus = "INITIATED"
                )
                speakAndDisplayResponse(item.message, "PROACTIVE_CONVERSATION", emotionResult = em)
                return@launch
            }

            // 3. Multi-Provider Streaming AI Engine (Sarvam, Gemini, Offline Gemma 3, Offline Smart, Groq, Local Server)
            var streamedTtsBridge: StreamingTtsSessionBridge? = null
            try {
                val chatHistory = if (settings.conversationMemoryEnabled) {
                    chatRepository.getRecentMessagesList(6)
                } else emptyList()
                val contextSummary = contextManager.buildPromptContextSummary()
                var aiFirstTokenMs = 0L

                val currentEmotionSnapshot = emotionDeferred.await().also { _currentEmotion.value = it.emotion }
                if (settings.spokenResponseEnabled) {
                    streamedTtsBridge = createStreamingTtsBridge(
                        settings = settings,
                        emotionResult = currentEmotionSnapshot,
                        turnStartTimeMs = turnStartTime,
                        sttLatencyMs = sttLatencyMs
                    )
                }

                if (settings.aiProvider.equals("GEMINI", ignoreCase = true)) {
                    val turn = multiProviderAiEngine.generateGeminiTurnWithTools(
                        userPrompt = resolvedCommand,
                        conversationHistory = chatHistory,
                        personalMemories = memories,
                        settings = settings,
                        recentSearchContext = lastSearchResults,
                        toolExecutor = createGeminiToolExecutor(),
                        contextSummary = contextSummary,
                        mentorGuidance = emotionalAssessment.mentorPromptGuidance,
                        onPartialToken = { partial ->
                            _assistantStatus.value = _assistantStatus.value.copy(
                                streamingText = partial,
                                aiConnectionState = "STREAMING",
                                statusMessage = "NEXOR is responding…"
                            )
                        },
                        onSentenceReady = { sentence ->
                            streamedTtsBridge?.enqueueSentence(sentence)
                        },
                        onFirstTokenLatencyMs = { ttft ->
                            aiFirstTokenMs = ttft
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

                    val responseEmotion = emotionEngine.analyze(turn.responseText)
                    if (responseEmotion.emotion != NexorEmotion.NEUTRAL) {
                        _currentEmotion.value = responseEmotion.emotion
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

                    val streamedAlready = streamedTtsBridge?.hasEnqueuedAny == true && turn.pendingConfirmation == null
                    if (streamedAlready) {
                        finalizeStreamedResponse(
                            bridge = streamedTtsBridge!!,
                            responseText = turn.responseText,
                            actionType = turn.actionId,
                            searchResultsJson = turn.searchResultsJson,
                            settings = settings,
                            turnStartTimeMs = turnStartTime,
                            sttLatencyMs = sttLatencyMs,
                            aiFirstTokenMs = aiFirstTokenMs.takeIf { it > 0L } ?: latency,
                            aiTotalMs = latency,
                            responseRoute = "GEMINI_STREAM"
                        )
                    } else {
                        streamedTtsBridge?.abortIfUnusedOrReplaced()
                        speakAndDisplayResponse(
                            responseText = turn.responseText,
                            actionType = turn.actionId,
                            searchResultsJson = turn.searchResultsJson,
                            emotionResult = currentEmotionSnapshot,
                            turnStartTimeMs = turnStartTime,
                            sttLatencyMs = sttLatencyMs,
                            aiFirstTokenMs = aiFirstTokenMs.takeIf { it > 0L } ?: latency,
                            aiTotalMs = latency,
                            responseRoute = "GEMINI"
                        )
                    }
                } else {
                    val useLocalMentor = settings.aiProvider.equals("OFFLINE_SMART", ignoreCase = true) &&
                        (emotionalAssessment.detectedMoodTag in setOf("STRESSED", "TIRED", "DISCOURAGED") ||
                            emotionalMentorEngine.isMentorTopic(resolvedCommand))

                    val aiResponse = if (useLocalMentor) {
                        val mentorText = emotionalMentorEngine.generateLocalMentorResponse(resolvedCommand, emotionalAssessment)
                        aiFirstTokenMs = (System.currentTimeMillis() - startTime).coerceAtLeast(1L)
                        mentorText
                    } else {
                        multiProviderAiEngine.generateResponseStreaming(
                            userPrompt = resolvedCommand,
                            conversationHistory = chatHistory,
                            personalMemories = memories,
                            settings = settings,
                            recentSearchContext = lastSearchResults,
                            contextSummary = contextSummary,
                            mentorGuidance = emotionalAssessment.mentorPromptGuidance,
                            onPartialToken = { partial ->
                                _assistantStatus.value = _assistantStatus.value.copy(
                                    streamingText = partial,
                                    aiConnectionState = "STREAMING",
                                    statusMessage = "NEXOR is responding…"
                                )
                            },
                            onSentenceReady = { sentence ->
                                streamedTtsBridge?.enqueueSentence(sentence)
                            },
                            onFirstTokenMs = { ttft ->
                                aiFirstTokenMs = ttft
                            }
                        )
                    }
                    val latency = liteRtLmEngine?.lastInferenceLatencyMs ?: (System.currentTimeMillis() - startTime)
                    val parsedPlan = intentPlanner.parseStructuredPlan(aiResponse, resolvedCommand)
                    if (parsedPlan.plan != null) {
                        streamedTtsBridge?.abortIfUnusedOrReplaced()
                        executePlanAndPublish(
                            plan = parsedPlan.plan,
                            settings = settings,
                            startTime = startTime,
                            spokenPrefix = parsedPlan.spokenText
                        )
                        return@launch
                    }
                    val directive = multiProviderAiEngine.parseAiActionDirective(aiResponse)

                    if (directive.toolName != null) {
                        streamedTtsBridge?.abortIfUnusedOrReplaced()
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
                                searchResultsJson = feedback.searchResultsJson,
                                emotionResult = currentEmotionSnapshot,
                                turnStartTimeMs = turnStartTime,
                                sttLatencyMs = sttLatencyMs,
                                aiFirstTokenMs = aiFirstTokenMs.takeIf { it > 0L } ?: latency,
                                aiTotalMs = latency,
                                responseRoute = "${settings.aiProvider}_TOOL"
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
                        val responseEmotion = emotionEngine.analyze(cleanReply)
                        if (responseEmotion.emotion != NexorEmotion.NEUTRAL) {
                            _currentEmotion.value = responseEmotion.emotion
                        }
                        _assistantStatus.value = _assistantStatus.value.copy(
                            streamingText = "",
                            lastInferenceLatencyMs = latency,
                            lastActionId = "AI_QUERY",
                            lastActionStatus = "SUCCESS",
                            aiConnectionState = "READY",
                            lastAiError = null
                        )
                        val routeLabel = "${settings.aiProvider}_STREAM"
                        if (streamedTtsBridge?.hasEnqueuedAny == true) {
                            finalizeStreamedResponse(
                                bridge = streamedTtsBridge,
                                responseText = cleanReply,
                                actionType = actionTag,
                                searchResultsJson = null,
                                settings = settings,
                                turnStartTimeMs = turnStartTime,
                                sttLatencyMs = sttLatencyMs,
                                aiFirstTokenMs = aiFirstTokenMs.takeIf { it > 0L } ?: latency,
                                aiTotalMs = latency,
                                responseRoute = routeLabel
                            )
                        } else {
                            streamedTtsBridge?.abortIfUnusedOrReplaced()
                            speakAndDisplayResponse(
                                responseText = cleanReply,
                                actionType = actionTag,
                                emotionResult = currentEmotionSnapshot,
                                turnStartTimeMs = turnStartTime,
                                sttLatencyMs = sttLatencyMs,
                                aiFirstTokenMs = aiFirstTokenMs.takeIf { it > 0L } ?: latency,
                                aiTotalMs = latency,
                                responseRoute = settings.aiProvider
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                streamedTtsBridge?.abortIfUnusedOrReplaced()
                _assistantStatus.value = _assistantStatus.value.copy(streamingText = "")
                throw e
            } catch (e: Exception) {
                streamedTtsBridge?.abortIfUnusedOrReplaced()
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

                val fallbackResponse = if (emotionalAssessment.detectedMoodTag in setOf("STRESSED", "TIRED", "DISCOURAGED") ||
                    emotionalMentorEngine.isMentorTopic(resolvedCommand)
                ) {
                    emotionalMentorEngine.generateLocalMentorResponse(resolvedCommand, emotionalAssessment)
                } else {
                    multiProviderAiEngine.generateOfflineResponse(
                        prompt = resolvedCommand,
                        memories = memories,
                        recentSearchContext = lastSearchResults
                    )
                }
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
                    actionType = "OFFLINE_RESPONSE",
                    turnStartTimeMs = turnStartTime,
                    sttLatencyMs = sttLatencyMs,
                    aiFirstTokenMs = latency,
                    aiTotalMs = latency,
                    responseRoute = "OFFLINE_FALLBACK"
                )
            }
        }
    }

    private fun updateContextFromLocalResult(result: com.example.data.model.CommandResult) {
        contextManager.setClarification(result.clarification)
        when (result.actionId) {
            ActionRegistry.ACTION_OPEN_APP -> result.parameters["appName"]?.let { contextManager.recordAppOpened(it) }
            ActionRegistry.ACTION_READ_NOTIFICATIONS -> {
                val sender = result.parameters["sender"]
                if (!sender.isNullOrBlank()) {
                    contextManager.recordWhatsAppThread(sender = sender, incomingContext = result.speechResponse)
                }
            }
            ActionRegistry.ACTION_CALL_CONTACT,
            ActionRegistry.ACTION_FIND_CONTACT,
            ActionRegistry.ACTION_SEND_SMS -> {
                val cName = result.parameters["contact"] ?: result.parameters["recipient"] ?: result.parameters["query"]
                val cNum = (result.pendingAction as? PendingConfirmationAction.CallContact)?.phoneNumber
                    ?: (result.pendingAction as? PendingConfirmationAction.SendSms)?.recipientOrNumber
                if (!cName.isNullOrBlank()) contextManager.recordContactReferenced(cName, cNum)
            }
            ActionRegistry.ACTION_SEND_WHATSAPP -> {
                val recipient = result.parameters["recipient"]
                val msg = result.parameters["message"]
                val tone = WhatsAppReplyTone.fromString(result.parameters["tone"])
                if (!recipient.isNullOrBlank()) {
                    contextManager.recordWhatsAppThread(sender = recipient, draft = msg, tone = tone)
                }
            }
            ActionRegistry.ACTION_PLAY_MUSIC -> result.parameters["query"]?.let { contextManager.recordMusicQuery(it) }
            ActionRegistry.ACTION_WEB_SEARCH -> result.parameters["query"]?.let { contextManager.recordSearchQuery(it) }
        }
    }

    private fun isIdleOrProactiveCuriosityRequest(lower: String): Boolean {
        val phrases = listOf(
            "nothing, just sitting", "nothing just sitting", "just sitting", "i'm bored", "im bored",
            "feeling bored", "bore ho raha", "kuch nahi bas baitha", "surprise me",
            "ask me something", "tell me something interesting", "kuch interesting batao"
        )
        return phrases.any { lower == it || lower.contains(it) }
    }

    private suspend fun handleWhatsAppDraftRefinementIfApplicable(
        cleanCommand: String,
        settings: NexorSettings
    ): Boolean {
        val lower = cleanCommand.lowercase(Locale.ROOT).trim()
        val sender = contextManager.lastWhatsAppSender
        val currentDraft = contextManager.lastWhatsAppDraft

        if (lower.contains("don't send") || lower.contains("dont send") || lower.contains("do not send") || lower.contains("just show")) {
            if (currentDraft != null && sender != null) {
                speakAndDisplayResponse(
                    "Got it, Boss — I won't send anything. Here's your draft for $sender:\n\"$currentDraft\"",
                    "WHATSAPP_DRAFT_PREVIEW"
                )
                return true
            }
        }

        val isRefinement = (lower.contains("make it") || lower.contains("reply ") || lower.contains("in hinglish") || lower.contains("in hindi") || lower.contains("casually")) &&
            WhatsAppReplyTone.detectRequestedTone(cleanCommand) != null

        if (isRefinement && currentDraft != null && sender != null) {
            val newTone = WhatsAppReplyTone.detectRequestedTone(cleanCommand) ?: WhatsAppReplyTone.FRIENDLY
            val updated = WhatsAppReplyAssistant.adjustDraftTone(currentDraft, newTone, sender)
            val prepared = whatsAppController.prepareDraft(sender, updated, newTone)
            contextManager.recordWhatsAppThread(sender = sender, draft = prepared.text, tone = newTone)

            val pendingMsg = PendingConfirmationAction.SendWhatsAppMessage(
                recipientOrGroup = prepared.recipient,
                message = prepared.text,
                replyTone = newTone.name,
                hasRemoteInput = prepared.hasRemoteInput,
                notificationKey = prepared.notificationKey
            )
            pendingAction = pendingMsg
            val reqResult = actionRegistry.createActionRequest(
                actionId = ActionRegistry.ACTION_SEND_WHATSAPP,
                parameters = pendingMsg.parameters,
                actionTitle = pendingMsg.actionTitle,
                targetRecipient = pendingMsg.targetRecipient,
                actionContent = pendingMsg.actionContent,
                consequences = pendingMsg.consequences
            )
            currentActionRequestId = reqResult.getOrNull()?.requestId
            _assistantStatus.value = _assistantStatus.value.copy(
                lastActionId = ActionRegistry.ACTION_SEND_WHATSAPP,
                lastActionStatus = "PENDING_APPROVAL",
                pendingAction = pendingMsg
            )
            speakAndDisplayResponse(
                "Boss, updated it to ${newTone.label.lowercase()} style for ${prepared.recipient}: \"${prepared.text}\". Should I send it?",
                "WHATSAPP_DRAFT_UPDATED"
            )
            return true
        }
        return false
    }

    private suspend fun handlePendingClarification(
        userReply: String,
        clarification: PendingClarification,
        settings: NexorSettings
    ): Boolean {
        when (clarification) {
            is PendingClarification.WhatsAppReadSelection -> {
                val lower = userReply.lowercase(Locale.ROOT).trim()
                val decision = contextManager.classifyYesNo(userReply)

                // Check if user named a specific sender ("Read Rahul's messages" or "Rahul")
                val chosenSender = clarification.senderNames.firstOrNull { sender ->
                    lower.contains(sender.lowercase(Locale.ROOT))
                }
                if (chosenSender != null) {
                    contextManager.clearClarification()
                    val (group, speech) = whatsAppController.readMessagesFromSender(chosenSender)
                    contextManager.recordWhatsAppThread(sender = chosenSender, incomingContext = speech)
                    if (group != null && group.hasMedia && group.mediaType == "PHOTO") {
                        contextManager.setClarification(
                            PendingClarification.WhatsAppPhotoCheck(
                                senderName = group.sender,
                                notificationKey = group.notificationKey,
                                mediaUriString = group.accessibleMediaUri
                            )
                        )
                    }
                    speakAndDisplayResponse(speech, "WHATSAPP_READ_SENDER")
                    return true
                }

                return when (decision) {
                    ClarificationDecision.AFFIRMATIVE -> {
                        contextManager.clearClarification()
                        if (clarification.senderNames.size == 1) {
                            val onlySender = clarification.senderNames.first()
                            val (_, speech) = whatsAppController.readMessagesFromSender(onlySender)
                            contextManager.recordWhatsAppThread(sender = onlySender, incomingContext = speech)
                            speakAndDisplayResponse(speech, "WHATSAPP_READ_SENDER")
                        } else {
                            val summary = whatsAppController.summarizeAllUnread()
                            speakAndDisplayResponse(summary, "WHATSAPP_SUMMARY")
                        }
                        true
                    }
                    ClarificationDecision.NEGATIVE -> {
                        contextManager.clearClarification()
                        speakAndDisplayResponse("Alright, Boss. Let me know whenever you want me to read your messages.", "CANCELLED")
                        true
                    }
                    ClarificationDecision.ALTERNATIVE -> {
                        contextManager.clearClarification()
                        false
                    }
                }
            }

            is PendingClarification.WhatsAppPhotoCheck -> {
                val lower = userReply.lowercase(Locale.ROOT).trim()
                val decision = contextManager.classifyYesNo(userReply)
                if (lower.contains("open") && !lower.contains("check")) {
                    contextManager.clearClarification()
                    val (_, msg) = whatsAppController.openChat(clarification.senderName)
                    speakAndDisplayResponse(msg, "OPEN_WHATSAPP_MEDIA")
                    return true
                }
                if (decision == ClarificationDecision.AFFIRMATIVE || lower.contains("check") || lower.contains("describe") || lower.contains("what is in")) {
                    contextManager.clearClarification()
                    val bitmap = whatsAppController.loadAccessibleBitmap(clarification.mediaUriString, clarification.notificationKey)
                    if (bitmap != null) {
                        val (ok, analysis) = multiProviderAiEngine.analyzeWhatsAppImage(
                            bitmap = bitmap,
                            senderName = clarification.senderName,
                            userQuestion = userReply,
                            settings = settings
                        )
                        contextManager.recordWhatsAppThread(sender = clarification.senderName, incomingContext = analysis)
                        speakAndDisplayResponse(analysis, if (ok) "WHATSAPP_IMAGE_ANALYSIS" else "WHATSAPP_IMAGE_FALLBACK")
                    } else {
                        speakAndDisplayResponse(
                            "Boss, ${clarification.senderName}'s notification only shows that a photo arrived — Android didn't expose the image file to NEXOR, so I haven't viewed it. You can open it in WhatsApp or pick the saved photo here for me to check.",
                            "WHATSAPP_IMAGE_UNAVAILABLE"
                        )
                    }
                    return true
                }
                if (decision == ClarificationDecision.NEGATIVE) {
                    contextManager.clearClarification()
                    speakAndDisplayResponse("No problem, Boss. Leaving ${clarification.senderName}'s photo unopened.", "CANCELLED")
                    return true
                }
                contextManager.clearClarification()
                return false
            }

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

            is PendingClarification.AlarmOrReminderTime -> {
                if (contextManager.classifyYesNo(userReply) == ClarificationDecision.NEGATIVE) {
                    contextManager.clearClarification()
                    speakAndDisplayResponse("Cancelled that ${clarification.kind.lowercase()}, Boss.", "CANCELLED")
                    return true
                }
                val combinedPrompt = "${clarification.originalUtterance} ${userReply.trim()}".trim()
                val parsed = NaturalTimeParser.parse(combinedPrompt, isAlarm = clarification.kind == "ALARM")
                    .let { if (it is TimeParseResult.Parsed) it else NaturalTimeParser.parse(userReply, isAlarm = clarification.kind == "ALARM") }
                if (parsed is TimeParseResult.Parsed) {
                    contextManager.clearClarification()
                    val capId = if (clarification.kind == "ALARM") "alarm.set" else "reminder.create"
                    val title = if (clarification.kind == "ALARM") "NEXOR Alarm" else clarification.title
                    val plan = TaskPlan(
                        originalRequest = combinedPrompt,
                        detectedLanguage = intentPlanner.detectLanguage(combinedPrompt),
                        summary = "${if (clarification.kind == "ALARM") "Set alarm" else "Create reminder"} for ${parsed.exactTimeDescription}",
                        steps = listOf(
                            TaskStep(
                                stepId = "step_1",
                                capabilityId = capId,
                                title = title,
                                inputParams = mapOf(
                                    "title" to title,
                                    "label" to title,
                                    "hour" to parsed.hour24.toString(),
                                    "minute" to parsed.minute.toString(),
                                    "triggerAtMillis" to parsed.triggerAtMillis.toString(),
                                    "repeatDaysCsv" to parsed.repeatDaysCsv,
                                    "timeHint" to combinedPrompt
                                )
                            )
                        )
                    )
                    executePlanAndPublish(plan, settings, System.currentTimeMillis())
                    return true
                }
                contextManager.clearClarification()
                return false
            }
        }
    }

    private suspend fun handleNotificationVoiceOrBusyFlow(
        cleanCommand: String,
        settings: NexorSettings
    ): Boolean {
        val lower = cleanCommand.lowercase(Locale.ROOT).trim()

        // 1. Follow-up to "You have unread messages — would you like me to handle your messages?"
        if (pendingBusyModeOffer) {
            pendingBusyModeOffer = false
            return when (contextManager.classifyYesNo(cleanCommand)) {
                ClarificationDecision.AFFIRMATIVE -> {
                    val liveThreads = WhatsAppNotificationCache.getAllThreads()
                    val firstThread = liveThreads.firstOrNull()
                    if (firstThread != null) {
                        val preview = firstThread.messages.lastOrNull()?.text.orEmpty()
                        NotificationAssistantEngine.publishIncomingEvent(
                            com.example.engine.control.IncomingNotificationEvent(
                                notificationKey = firstThread.notificationKey,
                                packageName = firstThread.packageName,
                                appName = firstThread.appName,
                                sender = firstThread.sender,
                                conversationTitle = firstThread.conversationTitle,
                                messageText = preview,
                                postTime = firstThread.latestTimestamp,
                                isWhatsApp = firstThread.packageName in setOf("com.whatsapp", "com.whatsapp.w4b"),
                                isUpdate = false,
                                canInlineReply = firstThread.canInlineReply
                            )
                        )
                        contextManager.recordWhatsAppThread(sender = firstThread.sender, incomingContext = preview)
                        speakAndDisplayResponse(
                            "Boss, newest message is from ${firstThread.sender} on ${firstThread.appName}: \"$preview\". Would you like me to reply that you're busy?",
                            "NOTIFICATION_READ"
                        )
                    } else {
                        val unreadDb = notificationRepository.getUnreadWhatsAppNotifications()
                        val newest = unreadDb.firstOrNull()
                        if (newest != null) {
                            contextManager.recordWhatsAppThread(sender = newest.senderOrTitle, incomingContext = newest.messageContent)
                            speakAndDisplayResponse(
                                "Boss, ${newest.appName} message from ${newest.senderOrTitle}: \"${newest.messageContent}\". Would you like me to reply?",
                                "NOTIFICATION_READ"
                            )
                        } else {
                            speakAndDisplayResponse("Boss, you have no unread notifications right now.", "NOTIFICATION_READ")
                        }
                    }
                    true
                }
                ClarificationDecision.NEGATIVE -> {
                    speakAndDisplayResponse("Got it, Boss. I'll leave your messages untouched.", "BUSY_MODE_DECLINED")
                    true
                }
                ClarificationDecision.ALTERNATIVE -> false
            }
        }

        // 2. Multi-turn "I'm busy" notification triage workflow
        val isPureBusyStatus = lower in setOf(
            "i'm busy", "im busy", "i am busy", "i'm busy right now", "im busy right now", "i am busy right now", "busy right now"
        )
        if (isPureBusyStatus) {
            val liveCount = WhatsAppNotificationCache.getAllThreads().size
            val dbUnreadCount = notificationRepository.getUnreadWhatsAppCount()
            val totalUnread = maxOf(liveCount, dbUnreadCount)
            if (totalUnread > 0) {
                pendingBusyModeOffer = true
                speakAndDisplayResponse(
                    "Got it, Boss. You have $totalUnread unread message(s) — would you like me to handle your messages?",
                    "BUSY_MODE_OFFER"
                )
                return true
            }
        }

        // Chronological notification queue navigation commands (even if reading session ended or between messages)
        if (lower in setOf("read the next message", "next message", "read next", "next notification", "agla message", "agla padho")) {
            val next = NotificationAssistantEngine.advanceToNextUnread()
            if (next != null) {
                speakAndDisplayResponse(
                    "Next message from ${next.sender} on ${next.appName}: \"${next.messageText}\". Would you like me to reply or read the next one?",
                    "NOTIFICATION_NEXT"
                )
            } else {
                speakAndDisplayResponse("Boss, there are no more unread messages in the queue.", "NOTIFICATION_QUEUE_EMPTY")
            }
            return true
        }
        if (lower in setOf("read the full message", "read full message", "full message", "poora message", "read entire message")) {
            val full = NotificationAssistantEngine.readFullActiveMessage()
            if (full != null) {
                speakAndDisplayResponse(full, "NOTIFICATION_READ_FULL")
            } else {
                speakAndDisplayResponse("Boss, there isn't an active message selected to read in full right now.", "NOTIFICATION_NONE")
            }
            return true
        }
        if (lower in setOf("stop reading", "stop reading notifications", "padhna band karo")) {
            val remaining = NotificationAssistantEngine.stopReadingAndClearCursor()
            speakAndDisplayResponse(
                if (remaining > 0) "Stopped reading notifications, Boss. $remaining unread message${if (remaining == 1) "" else "s"} left."
                else "Stopped reading notifications, Boss.",
                "NOTIFICATION_STOP_READING"
            )
            return true
        }

        // 3. Contextual follow-ups for an active announced notification
        val activeNotif = NotificationAssistantEngine.activeContext.value ?: return false

        if (lower.contains("don't disturb") || lower.contains("dont disturb") || lower.contains("do not disturb") ||
            lower.contains("pause notifications") || lower.contains("stop announcing")
        ) {
            preferencesRepository.updateNotificationAssistantSettings(realTimeVoiceAnnounce = false)
            NotificationAssistantEngine.clearActiveContext()
            speakAndDisplayResponse(
                "Okay Boss, I've paused real-time notification announcements. You can turn them back on anytime in Notification Settings.",
                "NOTIFICATIONS_PAUSED"
            )
            return true
        }

        if (lower in setOf("ignore", "ignore it", "dismiss", "skip", "skip it", "chhodo", "rehne do", "leave it")) {
            NotificationAssistantEngine.clearActiveContext()
            speakAndDisplayResponse("Ignored the notification from ${activeNotif.sender}, Boss.", "NOTIFICATION_IGNORED")
            return true
        }

        if (lower in setOf("read it", "read that", "read message", "padho", "sunao", "what did they say", "what does it say")) {
            if (activeNotif.packageName in setOf("com.whatsapp", "com.whatsapp.w4b")) {
                whatsAppController.markSenderNotificationsRead(activeNotif.sender)
            }
            contextManager.recordWhatsAppThread(sender = activeNotif.sender, incomingContext = activeNotif.messageText)
            speakAndDisplayResponse(
                "${activeNotif.appName} message from ${activeNotif.sender}: \"${activeNotif.messageText}\". Would you like me to reply?",
                "NOTIFICATION_READ"
            )
            return true
        }

        if (lower in setOf("reply", "reply to it", "reply to him", "reply to her", "jawab do", "reply karo")) {
            NotificationAssistantEngine.markAwaitingReplyBody(true)
            speakAndDisplayResponse(
                "What should I reply to ${activeNotif.sender} on ${activeNotif.appName}, Boss?",
                "NOTIFICATION_REPLY_PROMPT"
            )
            return true
        }

        val replyBody: String? = when {
            activeNotif.awaitingReplyBody -> cleanCommand
            lower.contains("reply that ") -> cleanCommand.substringAfter("reply that ", "").trim()
            lower.contains("reply ") && (lower.contains("busy") || lower.contains("later") || lower.contains("call")) ->
                cleanCommand.replace(Regex("^.*\\breply\\s+(?:that\\s+)?", RegexOption.IGNORE_CASE), "").trim()
            lower.startsWith("tell him ") -> cleanCommand.removePrefix("tell him ").removePrefix("Tell him ").trim()
            lower.startsWith("tell her ") -> cleanCommand.removePrefix("tell her ").removePrefix("Tell her ").trim()
            lower.startsWith("say ") -> cleanCommand.removePrefix("say ").removePrefix("Say ").trim()
            else -> null
        }?.takeIf { it.isNotBlank() }

        if (replyBody != null) {
            NotificationAssistantEngine.setPendingReplyDraft(replyBody)
            if (settings.confirmSensitiveReplies) {
                val plan = TaskPlan(
                    originalRequest = cleanCommand,
                    detectedLanguage = intentPlanner.detectLanguage(cleanCommand),
                    summary = "Reply to ${activeNotif.sender} on ${activeNotif.appName}",
                    steps = listOf(
                        TaskStep(
                            stepId = "step_reply",
                            capabilityId = "notifications.reply_active",
                            title = "Reply to ${activeNotif.sender}: \"$replyBody\"",
                            inputParams = mapOf(
                                "recipient" to activeNotif.sender,
                                "message" to replyBody,
                                "notificationKey" to activeNotif.notificationKey
                            ),
                            isExternallyVisibleSideEffect = true
                        )
                    )
                )
                executePlanAndPublish(plan, settings, System.currentTimeMillis())
            } else {
                val outcome = NotificationAssistantEngine.dispatchRemoteInputReply(
                    context = context,
                    notificationKey = activeNotif.notificationKey,
                    senderQuery = activeNotif.sender,
                    replyText = replyBody
                )
                NotificationAssistantEngine.clearActiveContext()
                _assistantStatus.value = _assistantStatus.value.copy(
                    lastActionId = "notifications.reply_active",
                    lastActionStatus = if (outcome.sent) "EXECUTED" else "FAILED"
                )
                speakAndDisplayResponse(outcome.summary, "NOTIFICATION_REPLY_SENT")
            }
            return true
        }

        return false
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

        // Allow refining or previewing a pending WhatsApp draft without accidentally cancelling or sending!
        if (action is PendingConfirmationAction.SendWhatsAppMessage) {
            if (clean.contains("don't send") || clean.contains("dont send") || clean.contains("do not send") || clean.contains("just show")) {
                currentActionRequestId?.let { actionRegistry.cancelAction(it) }
                pendingAction = null
                currentActionRequestId = null
                _assistantStatus.value = _assistantStatus.value.copy(pendingAction = null)
                contextManager.recordWhatsAppThread(
                    sender = action.recipientOrGroup,
                    draft = action.message,
                    tone = WhatsAppReplyTone.fromString(action.replyTone)
                )
                speakAndDisplayResponse(
                    "Got it, Boss — I didn't send it. Here's your draft for ${action.recipientOrGroup}:\n\"${action.message}\"",
                    "WHATSAPP_DRAFT_PREVIEW"
                )
                return
            }

            val requestedTone = WhatsAppReplyTone.detectRequestedTone(response)
            if (requestedTone != null && (clean.contains("make it") || clean.contains("reply ") || clean.contains("in hinglish") || clean.contains("in hindi") || clean.contains("casually"))) {
                val tuned = WhatsAppReplyAssistant.adjustDraftTone(action.message, requestedTone, action.recipientOrGroup)
                val updated = action.copy(message = tuned, replyTone = requestedTone.name)
                currentActionRequestId?.let { reqId ->
                    actionRegistry.updateActionDraft(reqId, updated.parameters)
                }
                setPendingAction(updated)
                contextManager.recordWhatsAppThread(sender = updated.recipientOrGroup, draft = tuned, tone = requestedTone)
                speakAndDisplayResponse(
                    "Updated to ${requestedTone.label.lowercase()} style, Boss: \"${tuned}\". Should I send it?",
                    "WHATSAPP_DRAFT_UPDATED"
                )
                return
            }
        }

        val isConfirmed = clean.contains("yes") || clean.contains("send") || clean.contains("confirm") ||
            clean.contains("haan") || clean.contains("bhej do") || clean.contains("ok") || clean.contains("theek hai") ||
            clean.contains("kar do") || clean.contains("call karo") || clean.contains("approve") || clean.contains("save")
        val isCancelled = clean.contains("no") || clean.contains("cancel") || clean.contains("nahi") ||
            clean.contains("mat bhejo") || clean.contains("reject") || clean.contains("ruk jao")

        val reqId = currentActionRequestId
        pendingAction = null
        currentActionRequestId = null
        _assistantStatus.value = _assistantStatus.value.copy(
            pendingAction = null,
            pendingTaskStep = null
        )

        if (action is PendingConfirmationAction.TaskPlanStepApproval) {
            scope.launch(Dispatchers.Main) {
                val approved = isConfirmed && !isCancelled
                val result = taskExecutor.resolvePendingApproval(approved)
                if (result != null) {
                    publishTaskResult(result, latencyMs = 0L)
                } else {
                    speakAndDisplayResponse("Action cancelled, Boss.", "CANCELLED")
                }
            }
            return
        }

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
                        val draft = WhatsAppMessageDraft(
                            recipient = action.recipientOrGroup,
                            text = action.message,
                            tone = WhatsAppReplyTone.fromString(action.replyTone),
                            hasRemoteInput = action.hasRemoteInput,
                            notificationKey = action.notificationKey
                        )
                        val (_, reply) = whatsAppController.sendConfirmedMessage(draft)
                        speakAndDisplayResponse(reply, "WHATSAPP_SENT")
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
                    is PendingConfirmationAction.TaskPlanStepApproval -> Unit
                }
            } else if (isCancelled) {
                if (reqId != null) actionRegistry.cancelAction(reqId)
                speakAndDisplayResponse("Action cancelled, Boss.", "CANCELLED")
            } else {
                if (reqId != null) actionRegistry.cancelAction(reqId)
                speakAndDisplayResponse("I didn't catch your confirmation, Boss. Action cancelled for safety.", "CANCELLED")
            }
        }
    }

    suspend fun triggerProactiveCheckIn(manual: Boolean = false, hourOverride: Int? = null): ProactivePromptItem? {
        val currentStatus = _assistantStatus.value
        val settings = getSettingsFast()
        if (!manual) {
            val timing = proactiveEngine.evaluateTiming(
                settings = settings,
                context = context,
                visualState = currentStatus.visualState,
                lastUserInteractionMs = lastUserInteractionMs,
                hourOfDayOverride = hourOverride
            )
            if (!timing.allowed) return null
        }
        val item = proactiveEngine.generateNextPrompt(settings, preferIdleCuriosity = manual)
        _assistantStatus.value = _assistantStatus.value.copy(proactivePrompt = item)
        if (manual || settings.proactiveDeliveryMode == "VOICE_AND_TEXT") {
            speakAndDisplayResponse(item.message, "PROACTIVE_CONVERSATION")
        } else if (settings.conversationMemoryEnabled) {
            withContext(Dispatchers.IO) {
                try {
                    chatRepository.addMessage(sender = "NEXOR", message = item.message, isVoice = false, intentAction = "PROACTIVE_CONVERSATION")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Skipped proactive chat persistence: ${e.message}")
                }
            }
        }
        return item
    }

    fun dismissProactivePrompt() {
        _assistantStatus.value = _assistantStatus.value.copy(proactivePrompt = null)
    }

    fun draftWhatsAppReplyForSender(
        senderName: String,
        userIntent: String = "",
        tone: WhatsAppReplyTone? = null,
        showDraftOnly: Boolean = false
    ) {
        scope.launch {
            val settings = getSettingsFast()
            val resolvedTone = tone ?: WhatsAppReplyTone.fromString(settings.preferredWhatsappReplyTone)
            val incomingContext = whatsAppController.getLatestUnreadContextForSender(senderName)
            val craftedText = multiProviderAiEngine.draftSmartWhatsAppReply(
                recipient = senderName,
                incomingContext = incomingContext,
                rawUserIntent = userIntent,
                tone = resolvedTone,
                settings = settings
            )
            val draft = whatsAppController.prepareDraft(senderName, craftedText, resolvedTone)
            contextManager.recordWhatsAppThread(sender = draft.recipient, incomingContext = incomingContext, draft = draft.text, tone = resolvedTone)

            if (showDraftOnly) {
                speakAndDisplayResponse(
                    "Boss, here's a ${resolvedTone.label.lowercase()} draft for ${draft.recipient} (not sent):\n\"${draft.text}\"",
                    "WHATSAPP_DRAFT_PREVIEW"
                )
                return@launch
            }

            val pending = PendingConfirmationAction.SendWhatsAppMessage(
                recipientOrGroup = draft.recipient,
                message = draft.text,
                replyTone = resolvedTone.name,
                hasRemoteInput = draft.hasRemoteInput,
                notificationKey = draft.notificationKey
            )
            val reqResult = actionRegistry.createActionRequest(
                actionId = ActionRegistry.ACTION_SEND_WHATSAPP,
                parameters = pending.parameters,
                actionTitle = pending.actionTitle,
                targetRecipient = pending.targetRecipient,
                actionContent = pending.actionContent,
                consequences = pending.consequences
            )
            currentActionRequestId = reqResult.getOrNull()?.requestId
            pendingAction = pending
            _assistantStatus.value = _assistantStatus.value.copy(
                lastActionId = ActionRegistry.ACTION_SEND_WHATSAPP,
                lastActionStatus = "PENDING_APPROVAL",
                pendingAction = pending
            )
            speakAndDisplayResponse(
                "Boss, I drafted this ${resolvedTone.label.lowercase()} reply for ${draft.recipient}: \"${draft.text}\". Ready whenever you confirm!",
                "WHATSAPP_SEND"
            )
        }
    }

    fun analyzeSelectedWhatsAppPhoto(
        uriString: String,
        senderName: String = "",
        userQuestion: String = ""
    ) {
        scope.launch {
            val settings = getSettingsFast()
            val bitmap = whatsAppController.loadAccessibleBitmap(uriString)
            if (bitmap == null) {
                speakAndDisplayResponse(
                    "Boss, I couldn't read that photo file cleanly — Android restricted access or the file couldn't be decoded.",
                    "WHATSAPP_IMAGE_UNAVAILABLE"
                )
                return@launch
            }
            _assistantStatus.value = _assistantStatus.value.copy(
                visualState = AssistantVisualState.PROCESSING,
                statusMessage = "Inspecting selected photo…"
            )
            val (ok, analysis) = multiProviderAiEngine.analyzeWhatsAppImage(
                bitmap = bitmap,
                senderName = senderName,
                userQuestion = userQuestion,
                settings = settings
            )
            if (senderName.isNotBlank()) {
                contextManager.recordWhatsAppThread(sender = senderName, incomingContext = analysis)
            }
            speakAndDisplayResponse(analysis, if (ok) "WHATSAPP_IMAGE_ANALYSIS" else "WHATSAPP_IMAGE_FALLBACK")
        }
    }

    fun modifyPendingActionDraft(newRecipient: String, newMessage: String) {
        val current = pendingAction ?: return
        val updated = when (current) {
            is PendingConfirmationAction.SendWhatsAppMessage ->
                current.copy(recipientOrGroup = newRecipient.trim(), message = newMessage.trim())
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

    fun cancelActiveTask(): Boolean {
        val cancelled = taskExecutor.cancelActiveTask()
        if (pendingAction is PendingConfirmationAction.TaskPlanStepApproval) {
            pendingAction = null
            _assistantStatus.value = _assistantStatus.value.copy(
                pendingAction = null,
                pendingTaskStep = null,
                lastActionStatus = "CANCELLED"
            )
        }
        return cancelled
    }

    private suspend fun executePlanAndPublish(
        plan: TaskPlan,
        settings: NexorSettings,
        startTime: Long,
        spokenPrefix: String = ""
    ) {
        val execCtx = TaskExecutionContext(
            planId = plan.planId,
            originalRequest = plan.originalRequest,
            allowCloudProcessing = !settings.aiProvider.equals("OFFLINE_SMART", ignoreCase = true) &&
                !settings.aiProvider.equals("OFFLINE_GEMMA", ignoreCase = true),
            preferredLanguage = settings.preferredResponseLanguage
        )
        val result = taskExecutor.executePlan(plan, execCtx)
        val latency = System.currentTimeMillis() - startTime
        publishTaskResult(result, latencyMs = latency, spokenPrefix = spokenPrefix)
    }

    private fun publishTaskResult(
        result: TaskResult,
        latencyMs: Long,
        spokenPrefix: String = ""
    ) {
        val lastStep = result.stepResults.lastOrNull()
        val actionId = lastStep?.capabilityId ?: "UNIVERSAL_TASK_PLAN"

        // Record short-term conversational references for follow-up commands
        result.stepResults.forEach { step ->
            val name = step.outputData["displayName"] ?: step.outputData["recipient"]
            val num = step.outputData["phoneNumber"]
            if (!name.isNullOrBlank()) contextManager.recordContactReferenced(name, num)
            val app = step.outputData["appName"]
            if (!app.isNullOrBlank()) contextManager.recordAppOpened(app)
            val searchJson = step.outputData["searchResultsJson"]
            if (!searchJson.isNullOrBlank()) {
                lastSearchResults = InternetSearchEngine.deserializeResults(searchJson)
            }
        }

        if (result.executionState == TaskExecutionState.AWAITING_APPROVAL && result.pendingApproval != null) {
            val wrapped = PendingConfirmationAction.TaskPlanStepApproval(result.pendingApproval)
            pendingAction = wrapped
            currentActionRequestId = null
            _assistantStatus.value = _assistantStatus.value.copy(
                streamingText = "",
                lastInferenceLatencyMs = latencyMs,
                lastActionId = result.pendingApproval.capabilityId,
                lastActionStatus = "PENDING_APPROVAL",
                pendingAction = wrapped,
                pendingTaskStep = result.pendingApproval,
                aiConnectionState = "READY"
            )
            speakAndDisplayResponse(result.summaryMessage, "TASK_PENDING_APPROVAL")
            return
        }

        val responseText = if (spokenPrefix.isNotBlank() && result.overallSuccess) {
            "$spokenPrefix\n${result.summaryMessage}"
        } else {
            result.summaryMessage
        }

        _assistantStatus.value = _assistantStatus.value.copy(
            streamingText = "",
            lastInferenceLatencyMs = latencyMs,
            lastActionId = actionId,
            lastActionStatus = result.executionState.name,
            lastVerificationResult = lastStep?.status?.name ?: result.executionState.name,
            pendingTaskStep = null,
            aiConnectionState = "READY",
            lastAiError = null
        )
        val searchJson = result.stepResults.firstNotNullOfOrNull { it.outputData["searchResultsJson"] }
        speakAndDisplayResponse(
            responseText = responseText,
            actionType = actionId,
            searchResultsJson = searchJson
        )
    }

    private fun computeEmotionalVoiceParams(
        settings: NexorSettings,
        emotionResult: EmotionResult?
    ): Pair<Float, Float> {
        if (!settings.emotionalVoiceEnabled || emotionResult == null) {
            return settings.speechRate to settings.speechPitch
        }
        val weight = when (settings.emotionIntensity.uppercase(Locale.ROOT)) {
            "LOW" -> 0.45f
            "HIGH" -> 1.35f
            else -> 1.0f
        }
        val rateDelta = (emotionResult.speechRateModifier - 1.0f) * weight
        val pitchDelta = (emotionResult.pitchModifier - 1.0f) * weight
        val effectiveRate = (settings.speechRate * (1.0f + rateDelta)).coerceIn(0.65f, 1.65f)
        val effectivePitch = (settings.speechPitch * (1.0f + pitchDelta)).coerceIn(0.70f, 1.50f)
        return effectiveRate to effectivePitch
    }

    private fun recordLatencyUpdate(
        sttLatencyMs: Long? = null,
        aiFirstTokenMs: Long? = null,
        aiTotalMs: Long? = null,
        ttsFirstAudioMs: Long? = null,
        ttsTotalMs: Long? = null,
        endToEndMs: Long? = null,
        responseRoute: String? = null
    ) {
        val prev = _assistantStatus.value.latencyMetrics
        _assistantStatus.value = _assistantStatus.value.copy(
            latencyMetrics = prev.copy(
                sttLatencyMs = sttLatencyMs?.takeIf { it > 0L } ?: prev.sttLatencyMs,
                aiFirstTokenLatencyMs = aiFirstTokenMs?.takeIf { it > 0L } ?: prev.aiFirstTokenLatencyMs,
                aiTotalLatencyMs = aiTotalMs?.takeIf { it > 0L } ?: prev.aiTotalLatencyMs,
                ttsFirstAudioLatencyMs = ttsFirstAudioMs?.takeIf { it > 0L } ?: prev.ttsFirstAudioLatencyMs,
                ttsTotalLatencyMs = ttsTotalMs?.takeIf { it > 0L } ?: prev.ttsTotalLatencyMs,
                endToEndLatencyMs = endToEndMs?.takeIf { it > 0L } ?: prev.endToEndLatencyMs,
                lastResponseRoute = responseRoute ?: prev.lastResponseRoute,
                cachedTtsHits = totalTtsCacheHits()
            )
        )
    }

    private inner class StreamingTtsSessionBridge(
        private val settings: NexorSettings,
        private val emotionResult: EmotionResult?,
        private val turnStartTimeMs: Long,
        private val sttLatencyMs: Long
    ) {
        private val sessionLock = Any()
        private var sessionOpened = false
        @Volatile
        private var aborted = false
        private var activeBackend = "NONE"
        @Volatile
        private var firstEnqueueAtMs = 0L
        private val streamedSentences = mutableListOf<String>()

        @Volatile
        var hasEnqueuedAny: Boolean = false
            private set

        fun enqueueSentence(sentence: String) {
            val clean = sentence.trim()
            if (clean.isBlank()) return
            val backendToUse: String
            synchronized(sessionLock) {
                if (aborted) return
                streamedSentences.add(clean)
                if (!sessionOpened) {
                    sessionOpened = true
                    firstEnqueueAtMs = System.currentTimeMillis()
                    scope.launch(Dispatchers.Main) {
                        speechRecognizer?.stopListening()
                    }
                    pauseWakeWordListening()
                    activeBackend = openStreamingBackendLocked(clean)
                }
                backendToUse = activeBackend
                if (backendToUse != "NONE") {
                    hasEnqueuedAny = true
                }
            }
            when (backendToUse) {
                "ELEVENLABS" -> elevenLabsTts.enqueueSentence(clean)
                "SARVAM_TTS" -> sarvamTts.enqueueSentence(clean)
                "ANDROID_TTS" -> ttsManager?.enqueueStreamingSentence(clean)
            }
        }

        private fun openStreamingBackendLocked(firstSentence: String): String {
            elevenLabsTts.stop()
            sarvamTts.stop()
            ttsManager?.stop()

            val speechLang = resolveSpeechLanguage(firstSentence, settings.preferredResponseLanguage, settings.ttsLanguage)
            val (effectiveRate, effectivePitch) = computeEmotionalVoiceParams(settings, emotionResult)
            val provider = settings.ttsProvider.uppercase(Locale.ROOT)

            val onStreamingStart = {
                if (!aborted) {
                    val now = System.currentTimeMillis()
                    val ttsFirst = (now - firstEnqueueAtMs).coerceAtLeast(1L)
                    val endToEnd = if (turnStartTimeMs > 0L) (now - turnStartTimeMs).coerceAtLeast(1L) else 0L
                    _assistantStatus.value = _assistantStatus.value.copy(
                        visualState = AssistantVisualState.SPEAKING,
                        isTtsSpeaking = true,
                        isTtsPaused = false,
                        ttsPlaybackState = "PLAYING",
                        statusMessage = "Speaking…"
                    )
                    recordLatencyUpdate(
                        sttLatencyMs = sttLatencyMs,
                        ttsFirstAudioMs = ttsFirst,
                        endToEndMs = endToEnd
                    )
                }
            }

            val onStreamingDone = {
                if (!aborted) {
                    val ttsTotal = if (firstEnqueueAtMs > 0L) {
                        (System.currentTimeMillis() - firstEnqueueAtMs).coerceAtLeast(1L)
                    } else 0L
                    recordLatencyUpdate(ttsTotalMs = ttsTotal)
                    handleSpeakingFinished()
                }
            }

            if (provider == "ELEVENLABS") {
                val (supported, reason) = elevenLabsTts.validateLanguageSupport(
                    languageCode = speechLang,
                    text = firstSentence,
                    modelId = settings.elevenLabsModelId
                )
                if (supported) {
                    _assistantStatus.value = _assistantStatus.value.copy(
                        visualState = AssistantVisualState.SPEAKING,
                        isTtsSpeaking = true,
                        isTtsPaused = false,
                        ttsPlaybackState = "BUFFERING",
                        activeTtsProvider = "ELEVENLABS",
                        lastTtsError = null,
                        statusMessage = "Streaming ElevenLabs voice…"
                    )
                    val started = elevenLabsTts.startStreamingSession(
                        scope = scope,
                        backendUrl = settings.elevenLabsBackendUrl,
                        modelId = settings.elevenLabsModelId,
                        speechRate = effectiveRate,
                        voiceId = settings.elevenLabsVoiceId,
                        onStateChanged = { state ->
                            if (aborted) return@startStreamingSession
                            when (state) {
                                ElevenLabsTtsEngine.PlaybackState.STREAMING_BUFFERING ->
                                    _assistantStatus.value = _assistantStatus.value.copy(
                                        visualState = AssistantVisualState.SPEAKING,
                                        isTtsSpeaking = true,
                                        isTtsPaused = false,
                                        ttsPlaybackState = "BUFFERING"
                                    )
                                ElevenLabsTtsEngine.PlaybackState.PLAYING ->
                                    _assistantStatus.value = _assistantStatus.value.copy(
                                        visualState = AssistantVisualState.SPEAKING,
                                        isTtsSpeaking = true,
                                        isTtsPaused = false,
                                        ttsPlaybackState = "PLAYING",
                                        statusMessage = "Speaking…"
                                    )
                                ElevenLabsTtsEngine.PlaybackState.PAUSED ->
                                    _assistantStatus.value = _assistantStatus.value.copy(
                                        visualState = AssistantVisualState.IDLE,
                                        isTtsSpeaking = false,
                                        isTtsPaused = true,
                                        ttsPlaybackState = "PAUSED",
                                        statusMessage = "Speech paused • Tap Play to resume"
                                    )
                                ElevenLabsTtsEngine.PlaybackState.IDLE ->
                                    _assistantStatus.value = _assistantStatus.value.copy(
                                        isTtsPaused = false,
                                        ttsPlaybackState = "IDLE"
                                    )
                                ElevenLabsTtsEngine.PlaybackState.ERROR ->
                                    _assistantStatus.value = _assistantStatus.value.copy(
                                        isTtsPaused = false,
                                        ttsPlaybackState = "ERROR"
                                    )
                            }
                        },
                        onStart = onStreamingStart,
                        onDone = onStreamingDone,
                        onError = { err ->
                            if (aborted) return@startStreamingSession
                            val remainingText = synchronized(sessionLock) {
                                streamedSentences.joinToString(" ")
                            }
                            if (remainingText.isNotBlank()) {
                                speakViaSarvamThenAndroid(
                                    text = remainingText,
                                    settings = settings,
                                    speechLang = speechLang,
                                    statusLabel = "Fallback voice active",
                                    priorError = err,
                                    speechRateOverride = effectiveRate,
                                    speechPitchOverride = effectivePitch,
                                    turnStartTimeMs = turnStartTimeMs,
                                    ttsStartMs = firstEnqueueAtMs
                                )
                            } else {
                                handleSpeakingFinished()
                            }
                        }
                    )
                    if (started) return "ELEVENLABS"
                } else {
                    Log.i(TAG, "Streaming fallback from ElevenLabs ($speechLang): $reason")
                }
            }

            if (provider == "ELEVENLABS" || provider == "SARVAM_TTS") {
                val sarvamProxyBase = multiProviderAiEngine.resolveSarvamProxyUrl(settings)
                val hasSarvam = sarvamTts.resolveProxyTtsUrl(sarvamProxyBase) != null || settings.sarvamApiKey.isNotBlank()
                if (hasSarvam) {
                    _assistantStatus.value = _assistantStatus.value.copy(
                        visualState = AssistantVisualState.SPEAKING,
                        isTtsSpeaking = true,
                        isTtsPaused = false,
                        ttsPlaybackState = "BUFFERING",
                        activeTtsProvider = "SARVAM_TTS",
                        lastTtsError = null,
                        statusMessage = "Streaming Sarvam voice ($speechLang)…"
                    )
                    val startedSarvam = sarvamTts.startStreamingSession(
                        scope = scope,
                        backendUrl = sarvamProxyBase,
                        directApiKey = settings.sarvamApiKey,
                        languageCode = speechLang,
                        speechRate = effectiveRate,
                        onStart = onStreamingStart,
                        onDone = onStreamingDone,
                        onError = { err ->
                            if (aborted) return@startStreamingSession
                            val remainingText = synchronized(sessionLock) {
                                streamedSentences.joinToString(" ")
                            }
                            if (remainingText.isNotBlank()) {
                                speakViaAndroidTts(
                                    text = remainingText,
                                    settings = settings,
                                    speechLang = speechLang,
                                    statusLabel = "Fallback voice active",
                                    priorError = err,
                                    speechRateOverride = effectiveRate,
                                    speechPitchOverride = effectivePitch,
                                    turnStartTimeMs = turnStartTimeMs,
                                    ttsStartMs = firstEnqueueAtMs
                                )
                            } else {
                                handleSpeakingFinished()
                            }
                        }
                    )
                    if (startedSarvam) return "SARVAM_TTS"
                }
            }

            val localTts = ttsManager
            if (localTts != null) {
                _assistantStatus.value = _assistantStatus.value.copy(
                    visualState = AssistantVisualState.SPEAKING,
                    isTtsSpeaking = true,
                    isTtsPaused = false,
                    ttsPlaybackState = "PLAYING",
                    activeTtsProvider = "ANDROID_TTS",
                    lastTtsError = null,
                    statusMessage = "Speaking…"
                )
                val startedLocal = localTts.startStreamingSession(
                    speechRate = effectiveRate,
                    speechPitch = effectivePitch,
                    languageCode = speechLang,
                    voiceName = settings.ttsVoiceName.ifBlank { null },
                    sentencePauseMs = settings.sentencePauseMs,
                    onStart = onStreamingStart,
                    onDone = onStreamingDone
                )
                if (startedLocal) return "ANDROID_TTS"
            }

            return "NONE"
        }

        fun finish() {
            val backend = synchronized(sessionLock) {
                if (aborted) return
                activeBackend
            }
            when (backend) {
                "ELEVENLABS" -> elevenLabsTts.finishStreamingSession()
                "SARVAM_TTS" -> sarvamTts.finishStreamingSession()
                "ANDROID_TTS" -> ttsManager?.finishStreamingSession()
                else -> handleSpeakingFinished()
            }
        }

        fun abortIfUnusedOrReplaced() {
            val wasOpened: Boolean
            synchronized(sessionLock) {
                if (aborted) return
                aborted = true
                wasOpened = sessionOpened
            }
            if (wasOpened) {
                elevenLabsTts.stop()
                sarvamTts.stop()
                ttsManager?.stop()
            }
        }
    }

    private fun createStreamingTtsBridge(
        settings: NexorSettings,
        emotionResult: EmotionResult?,
        turnStartTimeMs: Long,
        sttLatencyMs: Long
    ): StreamingTtsSessionBridge {
        return StreamingTtsSessionBridge(
            settings = settings,
            emotionResult = emotionResult,
            turnStartTimeMs = turnStartTimeMs,
            sttLatencyMs = sttLatencyMs
        )
    }

    private fun finalizeStreamedResponse(
        bridge: StreamingTtsSessionBridge,
        responseText: String,
        actionType: String,
        searchResultsJson: String?,
        settings: NexorSettings,
        turnStartTimeMs: Long,
        sttLatencyMs: Long,
        aiFirstTokenMs: Long,
        aiTotalMs: Long,
        responseRoute: String
    ) {
        if (settings.conversationMemoryEnabled) {
            scope.launch(Dispatchers.IO) {
                try {
                    chatRepository.addMessage(
                        sender = "NEXOR",
                        message = responseText,
                        isVoice = true,
                        intentAction = actionType,
                        searchResultsJson = searchResultsJson
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Skipped async streamed chat persistence: ${e.message}")
                }
            }
        }
        _assistantStatus.value = _assistantStatus.value.copy(
            currentSpokenText = responseText,
            lastTtsError = null
        )
        recordLatencyUpdate(
            sttLatencyMs = sttLatencyMs,
            aiFirstTokenMs = aiFirstTokenMs,
            aiTotalMs = aiTotalMs,
            responseRoute = responseRoute
        )
        bridge.finish()
    }

    private fun speakAndDisplayResponse(
        responseText: String,
        actionType: String,
        searchResultsJson: String? = null,
        emotionResult: EmotionResult? = null,
        turnStartTimeMs: Long = 0L,
        sttLatencyMs: Long = 0L,
        aiFirstTokenMs: Long = 0L,
        aiTotalMs: Long = 0L,
        responseRoute: String? = null
    ) {
        scope.launch(Dispatchers.Main) {
            val settings = getSettingsFast()
            if (settings.conversationMemoryEnabled) {
                scope.launch(Dispatchers.IO) {
                    try {
                        chatRepository.addMessage(
                            sender = "NEXOR",
                            message = responseText,
                            isVoice = true,
                            intentAction = actionType,
                            searchResultsJson = searchResultsJson
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "Skipped async response chat persistence: ${e.message}")
                    }
                }
            }

            val endToEndIfSilent = if (!settings.spokenResponseEnabled && turnStartTimeMs > 0L) {
                (System.currentTimeMillis() - turnStartTimeMs).coerceAtLeast(1L)
            } else null

            recordLatencyUpdate(
                sttLatencyMs = sttLatencyMs,
                aiFirstTokenMs = aiFirstTokenMs.takeIf { it > 0L } ?: aiTotalMs.takeIf { it > 0L },
                aiTotalMs = aiTotalMs,
                endToEndMs = endToEndIfSilent,
                responseRoute = responseRoute ?: actionType
            )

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

            val (effectiveRate, effectivePitch) = computeEmotionalVoiceParams(settings, emotionResult)
            val ttsStartMs = System.currentTimeMillis()

            speechRecognizer?.stopListening()
            pauseWakeWordListening()
            speakTextWithRouting(
                text = responseText,
                settings = settings,
                statusLabel = "Speaking…",
                speechRateOverride = effectiveRate,
                speechPitchOverride = effectivePitch,
                turnStartTimeMs = turnStartTimeMs,
                ttsStartMs = ttsStartMs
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
        statusLabel: String,
        speechRateOverride: Float? = null,
        speechPitchOverride: Float? = null,
        turnStartTimeMs: Long = 0L,
        ttsStartMs: Long = System.currentTimeMillis()
    ) {
        elevenLabsTts.stop()
        sarvamTts.stop()
        ttsManager?.stop()

        val effectiveRate = speechRateOverride ?: settings.speechRate
        val effectivePitch = speechPitchOverride ?: settings.speechPitch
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
                    priorError = reason,
                    speechRateOverride = effectiveRate,
                    speechPitchOverride = effectivePitch,
                    turnStartTimeMs = turnStartTimeMs,
                    ttsStartMs = ttsStartMs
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
                speechRate = effectiveRate,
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
                    val now = System.currentTimeMillis()
                    val ttsFirstMs = (now - ttsStartMs).coerceAtLeast(1L)
                    val endToEnd = if (turnStartTimeMs > 0L) (now - turnStartTimeMs).coerceAtLeast(1L) else 0L
                    _assistantStatus.value = _assistantStatus.value.copy(
                        visualState = AssistantVisualState.SPEAKING,
                        isTtsSpeaking = true,
                        isTtsPaused = false,
                        ttsPlaybackState = "PLAYING",
                        statusMessage = statusLabel
                    )
                    recordLatencyUpdate(ttsFirstAudioMs = ttsFirstMs, endToEndMs = endToEnd)
                },
                onDone = {
                    val ttsTotalMs = (System.currentTimeMillis() - ttsStartMs).coerceAtLeast(1L)
                    recordLatencyUpdate(ttsTotalMs = ttsTotalMs)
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
                        priorError = err,
                        speechRateOverride = effectiveRate,
                        speechPitchOverride = effectivePitch,
                        turnStartTimeMs = turnStartTimeMs,
                        ttsStartMs = ttsStartMs
                    )
                }
            )
        } else if (provider == "SARVAM_TTS") {
            speakViaSarvamThenAndroid(
                text = text,
                settings = settings,
                speechLang = speechLang,
                statusLabel = statusLabel,
                priorError = null,
                speechRateOverride = effectiveRate,
                speechPitchOverride = effectivePitch,
                turnStartTimeMs = turnStartTimeMs,
                ttsStartMs = ttsStartMs
            )
        } else {
            speakViaAndroidTts(
                text = text,
                settings = settings,
                speechLang = speechLang,
                statusLabel = statusLabel,
                priorError = null,
                speechRateOverride = effectiveRate,
                speechPitchOverride = effectivePitch,
                turnStartTimeMs = turnStartTimeMs,
                ttsStartMs = ttsStartMs
            )
        }
    }

    private fun speakViaSarvamThenAndroid(
        text: String,
        settings: NexorSettings,
        speechLang: String,
        statusLabel: String,
        priorError: String?,
        speechRateOverride: Float? = null,
        speechPitchOverride: Float? = null,
        turnStartTimeMs: Long = 0L,
        ttsStartMs: Long = System.currentTimeMillis()
    ) {
        val effectiveRate = speechRateOverride ?: settings.speechRate
        val effectivePitch = speechPitchOverride ?: settings.speechPitch
        val sarvamProxyBase = multiProviderAiEngine.resolveSarvamProxyUrl(settings)
        val hasSarvamProxy = sarvamTts.resolveProxyTtsUrl(sarvamProxyBase) != null
        val hasDirectKey = settings.sarvamApiKey.isNotBlank()

        if (!hasSarvamProxy && !hasDirectKey) {
            speakViaAndroidTts(
                text = text,
                settings = settings,
                speechLang = speechLang,
                statusLabel = "Fallback voice active",
                priorError = priorError ?: "Sarvam TTS backend or key not configured.",
                speechRateOverride = effectiveRate,
                speechPitchOverride = effectivePitch,
                turnStartTimeMs = turnStartTimeMs,
                ttsStartMs = ttsStartMs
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
            speechRate = effectiveRate,
            onStart = {
                val now = System.currentTimeMillis()
                val ttsFirstMs = (now - ttsStartMs).coerceAtLeast(1L)
                val endToEnd = if (turnStartTimeMs > 0L) (now - turnStartTimeMs).coerceAtLeast(1L) else 0L
                _assistantStatus.value = _assistantStatus.value.copy(
                    visualState = AssistantVisualState.SPEAKING,
                    isTtsSpeaking = true,
                    isTtsPaused = false,
                    ttsPlaybackState = "PLAYING",
                    statusMessage = statusLabel
                )
                recordLatencyUpdate(ttsFirstAudioMs = ttsFirstMs, endToEndMs = endToEnd)
            },
            onDone = {
                val ttsTotalMs = (System.currentTimeMillis() - ttsStartMs).coerceAtLeast(1L)
                recordLatencyUpdate(ttsTotalMs = ttsTotalMs)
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
                    priorError = priorError ?: sarvamErr,
                    speechRateOverride = effectiveRate,
                    speechPitchOverride = effectivePitch,
                    turnStartTimeMs = turnStartTimeMs,
                    ttsStartMs = ttsStartMs
                )
            }
        )
    }

    private fun speakViaAndroidTts(
        text: String,
        settings: NexorSettings,
        speechLang: String,
        statusLabel: String,
        priorError: String?,
        speechRateOverride: Float? = null,
        speechPitchOverride: Float? = null,
        turnStartTimeMs: Long = 0L,
        ttsStartMs: Long = System.currentTimeMillis()
    ) {
        val effectiveRate = speechRateOverride ?: settings.speechRate
        val effectivePitch = speechPitchOverride ?: settings.speechPitch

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
                speechRate = effectiveRate,
                speechPitch = effectivePitch,
                languageCode = speechLang,
                voiceName = settings.ttsVoiceName.ifBlank { null },
                sentencePauseMs = settings.sentencePauseMs,
                onStart = {
                    val now = System.currentTimeMillis()
                    val ttsFirstMs = (now - ttsStartMs).coerceAtLeast(1L)
                    val endToEnd = if (turnStartTimeMs > 0L) (now - turnStartTimeMs).coerceAtLeast(1L) else 0L
                    _assistantStatus.value = _assistantStatus.value.copy(
                        visualState = AssistantVisualState.SPEAKING,
                        isTtsSpeaking = true,
                        isTtsPaused = false,
                        ttsPlaybackState = "PLAYING"
                    )
                    recordLatencyUpdate(ttsFirstAudioMs = ttsFirstMs, endToEndMs = endToEnd)
                },
                onDone = {
                    val ttsTotalMs = (System.currentTimeMillis() - ttsStartMs).coerceAtLeast(1L)
                    recordLatencyUpdate(ttsTotalMs = ttsTotalMs)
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
            if (isInCallMode) {
                _assistantStatus.value = _assistantStatus.value.copy(
                    visualState = AssistantVisualState.IDLE,
                    isTtsSpeaking = false,
                    isTtsPaused = false,
                    ttsPlaybackState = "IDLE",
                    isMicActive = false,
                    statusMessage = "Call active • Assistant paused"
                )
                return@launch
            }
            val settings = getSettingsFast()

            _assistantStatus.value = _assistantStatus.value.copy(
                visualState = AssistantVisualState.WAITING,
                isTtsSpeaking = false,
                isTtsPaused = false,
                ttsPlaybackState = "IDLE",
                isMicActive = false,
                statusMessage = if (settings.continuousConversationEnabled) "Waiting for speech…" else "Ready"
            )

            if (settings.continuousConversationEnabled && !settings.emergencyMicMute && !isInCallMode) {
                delay(550)
                if (_assistantStatus.value.visualState == AssistantVisualState.WAITING && !settings.emergencyMicMute && !isInCallMode) {
                    wakeWordDetector?.stopListeningAndAwaitRelease()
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
            if (!hasRecordAudioPermission() || isEnrollingVoice || isInCallMode) return@launch
            val settings = getSettingsFast()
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
            if (!hasRecordAudioPermission() || isEnrollingVoice || isInCallMode) return@launch
            val settings = getSettingsFast()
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
        receptionistListenIntercept = null
        speechRecognizer?.destroy()
        wakeWordDetector?.stopListening()
        musicPlayerController?.release()
        elevenLabsTts.stop()
        sarvamTts.stop()
        ttsManager?.shutdown()
        isInitialized = false
    }
}
