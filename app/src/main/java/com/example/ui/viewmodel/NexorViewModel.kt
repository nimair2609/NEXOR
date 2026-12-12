package com.example.ui.viewmodel

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.NexorApplication
import com.example.alarm.AlarmScheduleResult
import com.example.alarm.NaturalTimeParser
import com.example.data.local.entity.CallSummaryEntity
import com.example.data.local.entity.ChatMessageEntity
import com.example.data.local.entity.MemoryEntity
import com.example.data.local.entity.NotificationRecordEntity
import com.example.data.local.entity.PrivacyAuditEntity
import com.example.data.local.entity.ScheduledReminderEntity
import com.example.data.local.entity.VoiceProfileEntity
import com.example.data.repository.CallScriptProfile
import com.example.data.repository.CallScriptTemplate
import com.example.engine.PriorityStateSnapshot
import com.example.media.LocalAudioTrack
import com.example.media.MusicPlaybackUiState
import com.example.media.NexorMusicLibrary
import com.example.media.YouTubeIframeController
import com.example.media.YouTubePlaybackUiState
import com.example.data.model.AssistantStatus
import com.example.data.model.AssistantVisualState
import com.example.data.model.PendingConfirmationAction
import com.example.data.model.PermissionPromptRequest
import com.example.data.repository.NexorSettings
import com.example.engine.call.CallAiUiState
import com.example.engine.call.ReceptionistUiState
import com.example.engine.call.RtpSessionTelemetry
import com.example.engine.call.SipAccountConfig
import com.example.engine.call.SipEngineUiState
import com.example.engine.call.SipTransportProtocol
import com.example.engine.call.VoipBridgeStatus
import com.example.engine.voice.SpeakerVerifier
import com.example.engine.voice.WakeWordDiagnostics
import com.example.service.NexorAccessibilityService
import com.example.service.NexorVoiceService
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import com.example.engine.ai.EmotionEngine
import com.example.engine.ai.LiteRtLmEngine
import com.example.engine.ai.NexorEmotion
import com.example.engine.control.WhatsAppNotificationCache
import com.example.engine.control.WhatsAppReplyTone
import com.example.engine.control.WhatsAppSenderGroup
import com.example.engine.task.TaskHistoryRecord
import com.example.engine.task.TaskProgress
import com.example.engine.voice.ElevenLabsTtsEngine
import com.example.security.NexorPermissionEngine
import com.example.security.PermissionSnapshot
import com.example.security.PermissionState
import com.example.security.ScreenControlStatus
import com.example.service.NexorNotificationListenerService
import com.example.telecom.DialerRoleStatus
import com.example.telecom.TelecomUiState
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ModelImportUiState(
    val isImporting: Boolean = false,
    val importProgress: Float = 0f,
    val bytesCopied: Long = 0L,
    val totalBytes: Long = 0L,
    val statusMessage: String = "",
    val modelState: LiteRtLmEngine.State = LiteRtLmEngine.State.UNINITIALIZED,
    val modelVerificationStatus: LiteRtLmEngine.ModelVerificationStatus = LiteRtLmEngine.ModelVerificationStatus.NOT_FOUND,
    val modelFileName: String? = null,
    val modelFileSizeBytes: Long = 0L,
    val modelFilePath: String? = null,
    val modelSha256: String? = null,
    val officialSha256: String = LiteRtLmEngine.OFFICIAL_SHA256,
    val expectedByteCount: Long = LiteRtLmEngine.EXPECTED_BYTE_COUNT,
    val isOfficialHashMatched: Boolean = false,
    val sourceUri: String? = null,
    val sourceFileSizeBytes: Long = 0L,
    val sourceSha256: String? = null,
    val isHashMatched: Boolean = true,
    val modelInfoSummary: String? = null,
    val technicalDetails: String? = null,
    val errorMessage: String? = null,
    val rawNativeError: String? = null,
    val runtimeVersion: String = LiteRtLmEngine.RUNTIME_VERSION,
    val supportedBackend: String = "CPU (MediaTek Dimensity 6300 compatible)",
    val isTesting: Boolean = false,
    val testResponse: String? = null
)

data class EnrollmentState(
    val step: Int = 0, // 0 = not started, 1..3 = recording sample, 4 = enrolled
    val isRecording: Boolean = false,
    val progress: Float = 0f,
    val samplesCollected: Int = 0,
    val statusMessage: String = "Tap to start voice enrollment"
)

data class DiagnosticsReport(
    val deviceModel: String = "${Build.MANUFACTURER} ${Build.MODEL}",
    val isTargetOppo: Boolean = Build.MODEL.contains("CPH2667", ignoreCase = true) ||
        Build.MODEL.contains("CPH2639", ignoreCase = true) ||
        Build.MANUFACTURER.contains("OPPO", ignoreCase = true),
    val androidVersion: String = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
    val hasMicPermission: Boolean = false,
    val hasNotificationPermission: Boolean = false,
    val hasNotificationListenerAccess: Boolean = false,
    val isBatteryOptimizedIgnored: Boolean = false,
    val hasContactsPermission: Boolean = false,
    val hasCallPermission: Boolean = false,
    val hasCameraPermission: Boolean = false,
    val hasAccessibilityEnabled: Boolean = false,
    val hasReadPhoneStatePermission: Boolean = false,
    val hasAnswerPhoneCallsPermission: Boolean = false,
    val isNexorDefaultDialer: Boolean = false,
    val lastVerifiedAtMs: Long = 0L,
    val isNotificationListenerBound: Boolean = false,
    val isAccessibilityServiceBound: Boolean = false,
    val dialerPermissionState: PermissionState = PermissionState.NOT_GRANTED,
    val notificationListenerPermissionState: PermissionState = PermissionState.NOT_GRANTED,
    val accessibilityPermissionState: PermissionState = PermissionState.NOT_GRANTED,
    val hasRestrictedSettingsGuideNeeded: Boolean = false,
    val hasDeviceAdminLock: Boolean = false,
    val hasBluetoothConnectPermission: Boolean = false
)

class NexorViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as NexorApplication
    private val orchestrator = app.orchestrator
    private val memoryRepo = app.memoryRepository
    private val chatRepo = app.chatRepository
    private val notifRepo = app.notificationRepository
    private val voiceRepo = app.voiceAuthRepository
    private val prefsRepo = app.preferencesRepository
    private val speakerVerifier = SpeakerVerifier()

    private val noteRepo = app.noteRepository
    private val backupMgr = app.backupManager
    private val privacyAuditRepo = app.privacyAuditRepository
    private val callSummaryRepo = app.callSummaryRepository
    private val taskHistoryRepo = app.taskHistoryRepository
    private val alarmReminderRepo = app.alarmReminderRepository
    private val alarmScheduler = app.nexorAlarmScheduler
    private val musicController = app.musicPlayerController
    private val dialerRoleManager = app.dialerRoleManager
    private val callManager = app.callManager
    private val callAiController = app.callAiAssistantController
    val liteRtLmEngine = app.liteRtLmEngine
    private val multiProviderEngine = com.example.engine.ai.MultiProviderAiEngine(
        liteRtLmEngine = liteRtLmEngine,
        context = app.applicationContext
    )
    val isHardwareKeystoreAvailable: Boolean
        get() = app.cryptoManager.isHardwareKeystoreAvailable
    val appCheckConfigured: Boolean
        get() = com.example.security.AppCheckStatus.isConfigured
    val appCheckProviderMode: String
        get() = com.example.security.AppCheckStatus.providerMode
    val appCheckLastError: String?
        get() = com.example.security.AppCheckStatus.lastError

    val assistantStatus: StateFlow<AssistantStatus> = orchestrator.assistantStatus
    val audioWaveRms: StateFlow<Float> = orchestrator.audioWaveRms
    val taskProgress: StateFlow<TaskProgress?> = orchestrator.taskProgress
    val telecomUiState: StateFlow<TelecomUiState> = callManager.uiState
    val callAiUiState: StateFlow<CallAiUiState> = callAiController.uiState
    val receptionistState: StateFlow<ReceptionistUiState> = app.callReceptionistController.uiState
    val voipBridgeStatus: StateFlow<VoipBridgeStatus> = app.voipReceptionistAudioBridge.bridgeStatus
    val sipEngineState: StateFlow<SipEngineUiState> = app.voipReceptionistAudioBridge.sipEngineState
    val rtpTelemetry: StateFlow<RtpSessionTelemetry> = app.voipReceptionistAudioBridge.rtpTelemetry
    val priorityState: StateFlow<PriorityStateSnapshot> = app.priorityInterruptionEngine.state
    val musicUiState: StateFlow<MusicPlaybackUiState> = musicController.uiState
    val youTubeController: YouTubeIframeController = app.youTubeIframeController
    val youTubeUiState: StateFlow<YouTubePlaybackUiState> = app.youTubeIframeController.uiState
    val wakeWordDiagnostics: StateFlow<WakeWordDiagnostics> =
        orchestrator.wakeWordDetector?.diagnostics ?: MutableStateFlow(WakeWordDiagnostics()).asStateFlow()
    val callScripts: StateFlow<List<CallScriptTemplate>> = app.callScriptRepository.observeAllProfiles()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val scheduledReminders: StateFlow<List<ScheduledReminderEntity>> = alarmReminderRepo.allRemindersFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val registeredCapabilitiesCount: Int
        get() = orchestrator.capabilityRegistry.getAll().size

    val recentTaskHistory: StateFlow<List<TaskHistoryRecord>> = taskHistoryRepo.recentTasksFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentMessages: StateFlow<List<ChatMessageEntity>> = chatRepo.recentMessages
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val personalMemories: StateFlow<List<MemoryEntity>> = memoryRepo.allMemories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allNotes: StateFlow<List<com.example.data.local.entity.NoteEntity>> = noteRepo.allNotes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val whatsAppNotifications: StateFlow<List<NotificationRecordEntity>> = notifRepo.whatsAppNotifications
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val groupedWhatsAppThreads: StateFlow<List<WhatsAppSenderGroup>> = notifRepo.whatsAppNotifications
        .map { list ->
            val unread = list.filter { !it.isReadAloud }
            if (unread.isEmpty()) {
                emptyList()
            } else {
                unread.groupBy { WhatsAppNotificationCache.normalizeSenderName(it.senderOrTitle).lowercase() }
                    .values
                    .map { entries ->
                        val sortedNewestFirst = entries.sortedByDescending { it.postTime }
                        val sender = WhatsAppNotificationCache.normalizeSenderName(sortedNewestFirst.first().senderOrTitle)
                        val cachedThread = WhatsAppNotificationCache.findBestThreadForSender(sender)
                        val dbMsgs = sortedNewestFirst.reversed().map { it.messageContent.trim() }.filter { it.isNotBlank() }.distinct()
                        val cachedMsgs = cachedThread?.messages?.map { it.text.trim() }?.filter { it.isNotBlank() }.orEmpty()
                        val finalMsgs = if (cachedMsgs.size > dbMsgs.size) cachedMsgs else dbMsgs
                        val detectedMedia = cachedThread?.mediaType
                            ?: sortedNewestFirst.firstNotNullOfOrNull { WhatsAppNotificationCache.detectMediaTypeFromText(it.messageContent) }

                        WhatsAppSenderGroup(
                            sender = sender,
                            messageCount = finalMsgs.size.coerceAtLeast(entries.size),
                            unreadMessages = finalMsgs,
                            latestTimestamp = sortedNewestFirst.first().postTime,
                            hasMedia = detectedMedia != null || cachedThread?.hasMedia == true,
                            mediaType = detectedMedia ?: cachedThread?.mediaType,
                            accessibleMediaUri = cachedThread?.accessibleMediaUriString,
                            hasInlineBitmap = cachedThread?.hasInlineBitmap == true,
                            canInlineReply = cachedThread?.canInlineReply == true,
                            notificationKey = cachedThread?.notificationKey
                        )
                    }
                    .sortedByDescending { it.latestTimestamp }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<NexorSettings> = prefsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), NexorSettings())

    val privacyAuditLogs: StateFlow<List<PrivacyAuditEntity>> = privacyAuditRepo.auditLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val callSummaries: StateFlow<List<CallSummaryEntity>> = callSummaryRepo.allSummaries
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val voiceProfile: StateFlow<VoiceProfileEntity?> = voiceRepo.profileFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val actionAuditLogs: StateFlow<List<com.example.engine.control.action.ActionAuditRecord>> = orchestrator.actionRegistry.auditLogs

    private val emotionEngine = EmotionEngine()
    private val _currentEmotion = MutableStateFlow(NexorEmotion.NEUTRAL)
    val currentEmotion: StateFlow<NexorEmotion> = _currentEmotion.asStateFlow()

    private val _dialerRoleStatus = MutableStateFlow(dialerRoleManager.getStatus())
    val dialerRoleStatus: StateFlow<DialerRoleStatus> = _dialerRoleStatus.asStateFlow()

    private val _enrollmentState = MutableStateFlow(EnrollmentState())
    val enrollmentState: StateFlow<EnrollmentState> = _enrollmentState.asStateFlow()

    private val _diagnostics = MutableStateFlow(DiagnosticsReport())
    val diagnostics: StateFlow<DiagnosticsReport> = _diagnostics.asStateFlow()

    private val _permissionSnapshot = MutableStateFlow(PermissionSnapshot())
    val permissionSnapshot: StateFlow<PermissionSnapshot> = _permissionSnapshot.asStateFlow()

    private val _screenControlStatus = MutableStateFlow(app.screenControlManager.getStatus())
    val screenControlStatus: StateFlow<ScreenControlStatus> = _screenControlStatus.asStateFlow()

    private val _screenActionMessage = MutableStateFlow<String?>(null)
    val screenActionMessage: StateFlow<String?> = _screenActionMessage.asStateFlow()

    private val _modelImportState = MutableStateFlow(ModelImportUiState())
    val modelImportState: StateFlow<ModelImportUiState> = _modelImportState.asStateFlow()

    val connectionTestStatus = MutableStateFlow<String?>(null)
    val isTestingConnection = MutableStateFlow(false)
    val isTestingElevenLabs = MutableStateFlow(false)
    val elevenLabsTestResult = MutableStateFlow<ElevenLabsTtsEngine.ConnectionTestResult?>(null)
    val backupRestoreStatus = MutableStateFlow<String?>(null)

    val isVoiceServiceRunning: StateFlow<Boolean> = NexorVoiceService.isServiceRunning

    private val _pendingPermissionPrompt = MutableStateFlow<PermissionPromptRequest?>(null)
    val pendingPermissionPrompt: StateFlow<PermissionPromptRequest?> = _pendingPermissionPrompt.asStateFlow()

    // Temporary enrollment storage
    private val enrollmentPitchSamples = mutableListOf<Float>()
    private val enrollmentCentroidSamples = mutableListOf<Float>()
    private val enrollmentEnergySamples = mutableListOf<Float>()
    private var lastObservedDialerLost = false

    init {
        refreshDiagnostics()
        refreshModelStatus()
        viewModelScope.launch {
            NexorNotificationListenerService.isListenerConnected.collect {
                refreshDiagnostics()
            }
        }
        viewModelScope.launch {
            NexorAccessibilityService.isServiceConnected.collect {
                refreshDiagnostics()
            }
        }
        viewModelScope.launch {
            orchestrator.currentEmotion.collect { emotion ->
                _currentEmotion.value = emotion
            }
        }
    }

    fun onOrbTapped() {
        val status = assistantStatus.value
        val current = status.visualState
        when {
            current == AssistantVisualState.LISTENING -> orchestrator.stopManualListening()
            current == AssistantVisualState.SPEAKING || status.isTtsSpeaking || status.isTtsPaused ->
                orchestrator.interruptSpeakingAndListen()
            !hasRecordAudioPermission() -> {
                _pendingPermissionPrompt.value = PermissionPromptRequest(
                    permissionType = "RECORD_AUDIO",
                    title = "Microphone Access for Voice Control",
                    rationale = "NEXOR uses the microphone only when you tap the orb or enable \"Hey NR\" listening, keeping standby audio local.",
                    androidPermissions = listOf(Manifest.permission.RECORD_AUDIO)
                )
            }
            else -> orchestrator.startManualListening()
        }
    }

    fun hasRecordAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            getApplication(),
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun requestPermissionPrompt(request: PermissionPromptRequest) {
        _pendingPermissionPrompt.value = request
    }

    fun dismissPermissionPrompt() {
        _pendingPermissionPrompt.value = null
    }

    fun confirmEnableWakeWordAfterPermission() {
        viewModelScope.launch {
            if (hasRecordAudioPermission()) {
                prefsRepo.updateWakeWordEnabled(true)
                orchestrator.onAudioPermissionGranted()
                startVoiceServiceInternal()
            }
            _pendingPermissionPrompt.value = null
            refreshDiagnostics()
        }
    }

    private fun startVoiceServiceInternal() {
        val ctx = getApplication<Application>()
        if (!hasRecordAudioPermission()) return
        val intent = Intent(ctx, NexorVoiceService::class.java).apply {
            action = NexorVoiceService.ACTION_START
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ctx.startForegroundService(intent)
            } else {
                ctx.startService(intent)
            }
        } catch (_: Exception) { }
    }

    private fun stopVoiceServiceInternal() {
        val ctx = getApplication<Application>()
        val intent = Intent(ctx, NexorVoiceService::class.java).apply {
            action = NexorVoiceService.ACTION_STOP
        }
        try {
            ctx.startService(intent)
        } catch (_: Exception) { }
    }

    fun onEmergencyMuteTapped() {
        viewModelScope.launch {
            val isMuted = settings.value.emergencyMicMute
            prefsRepo.updateEmergencyMicMute(!isMuted)
        }
    }

    fun submitTextCommand(text: String) {
        if (text.isBlank()) return
        viewModelScope.launch {
            val analysis = emotionEngine.analyze(text)
            _currentEmotion.value = analysis.emotion
            orchestrator.stopManualListening()
            orchestrator.processCommand(text, isVoice = false)
        }
    }

    fun updateEmotionalPersonality(
        avatarEnabled: Boolean? = null,
        facialExpressions: Boolean? = null,
        emotionalVoice: Boolean? = null,
        autoReactions: Boolean? = null,
        speakingAnimation: Boolean? = null,
        intensity: String? = null,
        style: String? = null
    ) {
        viewModelScope.launch {
            prefsRepo.updateEmotionalPersonality(
                avatarEnabled = avatarEnabled,
                facialExpressions = facialExpressions,
                emotionalVoice = emotionalVoice,
                autoReactions = autoReactions,
                speakingAnimation = speakingAnimation,
                intensity = intensity,
                style = style
            )
        }
    }

    fun confirmPendingAction() {
        orchestrator.confirmPendingAction()
    }

    fun cancelPendingAction() {
        orchestrator.cancelPendingAction()
    }

    fun cancelActiveTask() {
        orchestrator.cancelActiveTask()
    }

    fun clearTaskHistory() {
        viewModelScope.launch {
            taskHistoryRepo.clearAll()
            privacyAuditRepo.logEvent("TASK_HISTORY_CLEARED", "User cleared encrypted task execution history.")
        }
    }

    fun onAudioPermissionGranted() {
        orchestrator.onAudioPermissionGranted()
    }

    // Voice Enrollment Workflow
    fun startVoiceEnrollmentSample(stepNumber: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            if (ContextCompat.checkSelfPermission(getApplication(), Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                withContext(Dispatchers.Main) {
                    _enrollmentState.value = _enrollmentState.value.copy(
                        isRecording = false,
                        statusMessage = "Microphone permission is required for voice enrollment. Please grant mic access."
                    )
                    _pendingPermissionPrompt.value = PermissionPromptRequest(
                        permissionType = "RECORD_AUDIO",
                        title = "Microphone Access for Voice Enrollment",
                        rationale = "NEXOR needs temporary microphone access to record 3 local voice samples and build your on-device speaker profile.",
                        androidPermissions = listOf(Manifest.permission.RECORD_AUDIO)
                    )
                }
                return@launch
            }

            _enrollmentState.value = _enrollmentState.value.copy(
                step = stepNumber,
                isRecording = true,
                statusMessage = "Listening… Say \"Hey NR, authorize NEXOR assistant\""
            )

            orchestrator.pauseWakeWordForEnrollment()

            val candidates = listOf(
                MediaRecorder.AudioSource.MIC to 16000,
                MediaRecorder.AudioSource.VOICE_RECOGNITION to 16000,
                MediaRecorder.AudioSource.MIC to 44100,
                MediaRecorder.AudioSource.DEFAULT to 8000
            )
            var audioRecord: AudioRecord? = null
            var activeSampleRate = 16000

            try {
                for ((source, rate) in candidates) {
                    val minBuf = try {
                        AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                    } catch (_: Exception) {
                        AudioRecord.ERROR_BAD_VALUE
                    }
                    if (minBuf <= 0) continue

                    val chosenBufferSize = maxOf(minBuf * 2, 4096)
                    val candidate = try {
                        AudioRecord(
                            source,
                            rate,
                            AudioFormat.CHANNEL_IN_MONO,
                            AudioFormat.ENCODING_PCM_16BIT,
                            chosenBufferSize
                        )
                    } catch (_: Exception) {
                        null
                    }
                    if (candidate != null && candidate.state == AudioRecord.STATE_INITIALIZED) {
                        audioRecord = candidate
                        activeSampleRate = rate
                        break
                    } else {
                        try {
                            candidate?.release()
                        } catch (_: Exception) {}
                    }
                }

                val initializedRecord = audioRecord
                if (initializedRecord == null) {
                    withContext(Dispatchers.Main) {
                        _enrollmentState.value = _enrollmentState.value.copy(
                            isRecording = false,
                            statusMessage = "Microphone audio track unavailable on this device. Tap to retry."
                        )
                    }
                    return@launch
                }

                initializedRecord.startRecording()
                if (initializedRecord.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    withContext(Dispatchers.Main) {
                        _enrollmentState.value = _enrollmentState.value.copy(
                            isRecording = false,
                            statusMessage = "Could not start microphone recording. Tap to retry."
                        )
                    }
                    return@launch
                }

                val buffer = ShortArray(activeSampleRate * 2) // 2 seconds sample
                var totalRead = 0
                while (totalRead < buffer.size) {
                    val read = initializedRecord.read(buffer, totalRead, buffer.size - totalRead)
                    if (read <= 0) break
                    totalRead += read
                }

                if (totalRead <= 0) {
                    withContext(Dispatchers.Main) {
                        _enrollmentState.value = _enrollmentState.value.copy(
                            isRecording = false,
                            statusMessage = "No audio captured from microphone. Tap to retry."
                        )
                    }
                    return@launch
                }

                val capturedSlice = if (totalRead == buffer.size) buffer else buffer.copyOf(totalRead)
                val features = speakerVerifier.extractFeatures(capturedSlice, activeSampleRate)
                enrollmentPitchSamples.add(features.estimatedPitchHz)
                enrollmentCentroidSamples.add(features.spectralCentroid)
                enrollmentEnergySamples.add(features.rmsEnergy)

                withContext(Dispatchers.Main) {
                    val samplesDone = stepNumber
                    if (samplesDone < 3) {
                        _enrollmentState.value = _enrollmentState.value.copy(
                            step = samplesDone,
                            isRecording = false,
                            samplesCollected = samplesDone,
                            progress = samplesDone / 3f,
                            statusMessage = "Sample $samplesDone of 3 recorded! Tap for next sample."
                        )
                    } else {
                        // All 3 samples recorded -> Compute owner baseline
                        val avgPitch = enrollmentPitchSamples.average().toFloat()
                        val avgCentroid = enrollmentCentroidSamples.average().toFloat()
                        val avgEnergy = enrollmentEnergySamples.average().toFloat()

                        voiceRepo.saveProfile(
                            ownerName = "Registered Owner",
                            sampleCount = 3,
                            pitchHz = avgPitch,
                            spectralCentroid = avgCentroid,
                            energyVariance = avgEnergy,
                            confirmationPhrase = "Hey NR authorize"
                        )
                        prefsRepo.updateVoiceAuthEnabled(true)

                        _enrollmentState.value = _enrollmentState.value.copy(
                            step = 4,
                            isRecording = false,
                            samplesCollected = 3,
                            progress = 1.0f,
                            statusMessage = "Voice enrollment complete! NEXOR is locked to your voice."
                        )
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _enrollmentState.value = _enrollmentState.value.copy(
                        isRecording = false,
                        statusMessage = "Recording failed: ${e.message}. Tap to retry."
                    )
                }
            } finally {
                try {
                    val rec = audioRecord
                    if (rec != null) {
                        if (rec.state == AudioRecord.STATE_INITIALIZED && rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                            rec.stop()
                        }
                        rec.release()
                    }
                } catch (_: Exception) {}
                orchestrator.resumeWakeWordAfterEnrollment()
            }
        }
    }

    fun resetVoiceEnrollment() {
        viewModelScope.launch {
            enrollmentPitchSamples.clear()
            enrollmentCentroidSamples.clear()
            enrollmentEnergySamples.clear()
            voiceRepo.resetProfile()
            prefsRepo.updateVoiceAuthEnabled(false)
            _enrollmentState.value = EnrollmentState(statusMessage = "Profile reset. Tap to enroll voice.")
        }
    }

    // Memory Actions
    fun addMemory(category: String, title: String, content: String) {
        viewModelScope.launch {
            memoryRepo.saveMemory(category, title, content)
        }
    }

    fun updateMemory(memory: MemoryEntity) {
        viewModelScope.launch {
            memoryRepo.updateMemory(memory)
        }
    }

    fun deleteMemory(memory: MemoryEntity) {
        viewModelScope.launch {
            memoryRepo.deleteMemory(memory)
        }
    }

    fun clearAllMemories() {
        viewModelScope.launch {
            memoryRepo.clearAll()
        }
    }

    // NEXOR 2.1: Proactive Companion, Emotional Mentor & WhatsApp Intelligence
    fun triggerProactiveCheckIn(manual: Boolean = true) {
        viewModelScope.launch(Dispatchers.IO) {
            orchestrator.triggerProactiveCheckIn(manual = manual)
        }
    }

    fun dismissProactivePrompt() {
        orchestrator.dismissProactivePrompt()
    }

    fun draftWhatsAppReply(
        senderName: String,
        userIntent: String = "",
        tone: WhatsAppReplyTone? = null,
        showDraftOnly: Boolean = false
    ) {
        orchestrator.draftWhatsAppReplyForSender(
            senderName = senderName,
            userIntent = userIntent,
            tone = tone,
            showDraftOnly = showDraftOnly
        )
    }

    fun analyzeSelectedWhatsAppPhoto(
        uriString: String,
        senderName: String = "",
        userQuestion: String = ""
    ) {
        orchestrator.analyzeSelectedWhatsAppPhoto(
            uriString = uriString,
            senderName = senderName,
            userQuestion = userQuestion
        )
    }

    fun updateProactiveConversationsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.updateProactiveConversationsEnabled(enabled) }
    }

    fun updateProactiveFrequency(frequency: String) {
        viewModelScope.launch { prefsRepo.updateProactiveFrequency(frequency) }
    }

    fun updateQuietHoursEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.updateQuietHoursEnabled(enabled) }
    }

    fun updateQuietHoursRange(startHour: Int, endHour: Int) {
        viewModelScope.launch { prefsRepo.updateQuietHoursRange(startHour, endHour) }
    }

    fun updateProactiveTopics(topicsCsv: String) {
        viewModelScope.launch { prefsRepo.updateProactiveTopics(topicsCsv) }
    }

    fun updateProactiveDeliveryMode(mode: String) {
        viewModelScope.launch { prefsRepo.updateProactiveDeliveryMode(mode) }
    }

    fun updateProactiveAllowMusicInterrupt(allowed: Boolean) {
        viewModelScope.launch { prefsRepo.updateProactiveAllowMusicInterrupt(allowed) }
    }

    fun updateEmotionalAnalysisEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.updateEmotionalAnalysisEnabled(enabled) }
    }

    fun updateVoiceToneCuesEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.updateVoiceToneCuesEnabled(enabled) }
    }

    fun updatePreferredWhatsappReplyTone(tone: String) {
        viewModelScope.launch { prefsRepo.updatePreferredWhatsappReplyTone(tone) }
    }

    // Settings Updates
    fun updateApiKey(key: String) {
        viewModelScope.launch {
            prefsRepo.updateCustomApiKey(key)
        }
    }

    fun updateWakeWordEnabled(enabled: Boolean) {
        if (enabled && !hasRecordAudioPermission()) {
            val perms = mutableListOf(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(getApplication(), Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                perms.add(Manifest.permission.POST_NOTIFICATIONS)
            }
            _pendingPermissionPrompt.value = PermissionPromptRequest(
                permissionType = "WAKE_GUARD_PERMS",
                title = "Enable Hands-Free \"Hey NR\" Guard",
                rationale = "Microphone access lets NEXOR detect \"Hey NR\" locally, and Notifications permission displays the mandatory active-mic indicator while running in background or screen-off.",
                androidPermissions = perms
            )
            return
        }
        viewModelScope.launch {
            prefsRepo.updateWakeWordEnabled(enabled)
            if (enabled) {
                startVoiceServiceInternal()
            } else {
                stopVoiceServiceInternal()
            }
        }
    }

    fun updateVoiceAuthEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.updateVoiceAuthEnabled(enabled)
        }
    }

    fun updateSpeechRate(rate: Float) {
        viewModelScope.launch {
            prefsRepo.updateSpeechRate(rate)
        }
    }

    fun updateSpeechPitch(pitch: Float) {
        viewModelScope.launch {
            prefsRepo.updateSpeechPitch(pitch)
        }
    }

    fun updateTtsLanguage(language: String) {
        viewModelScope.launch {
            prefsRepo.updateTtsLanguage(language)
        }
    }

    fun updateScreenOffListening(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.updateScreenOffListening(enabled)
        }
    }

    fun updateReadWhatsApp(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.updateReadWhatsAppNotifications(enabled)
        }
    }

    fun updateFilterOtp(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.updateFilterOtpNotifications(enabled)
        }
    }

    // AI Provider Configuration
    fun updateAiProvider(provider: String) {
        viewModelScope.launch {
            prefsRepo.updateAiProvider(provider)
        }
    }

    fun updateLocalServerConfig(url: String, model: String) {
        viewModelScope.launch {
            prefsRepo.updateLocalServerConfig(url, model)
        }
    }

    fun updateOpenAiConfig(baseUrl: String, model: String) {
        viewModelScope.launch {
            prefsRepo.updateOpenAiConfig(baseUrl, model)
        }
    }

    fun applyGroqPreset(apiKey: String = "") {
        viewModelScope.launch {
            prefsRepo.updateAiProvider("OPENAI_COMPATIBLE")
            prefsRepo.updateOpenAiConfig("https://api.groq.com/openai/v1", "llama-3.3-70b-versatile")
            if (apiKey.isNotBlank()) {
                prefsRepo.updateCustomApiKey(apiKey)
            }
        }
    }

    fun updateSarvamModel(model: String) {
        viewModelScope.launch {
            prefsRepo.updateSarvamModel(model)
        }
    }

    fun updateSarvamConfig(model: String, backendUrl: String, apiKey: String) {
        viewModelScope.launch {
            prefsRepo.updateSarvamConfig(model, backendUrl, apiKey)
        }
    }

    fun updateGeminiModel(model: String) {
        viewModelScope.launch {
            prefsRepo.updateGeminiModel(model)
        }
    }

    fun testAiConnection() {
        val currentSettings = settings.value
        isTestingConnection.value = true
        connectionTestStatus.value = "Testing ${currentSettings.aiProvider} connection…"

        viewModelScope.launch {
            val url = when (currentSettings.aiProvider.uppercase()) {
                "SARVAM" -> currentSettings.sarvamBackendUrl.ifBlank { currentSettings.elevenLabsBackendUrl }
                "LOCAL_SERVER" -> currentSettings.localServerUrl
                else -> currentSettings.openAiBaseUrl
            }
            val model = when (currentSettings.aiProvider.uppercase()) {
                "SARVAM" -> currentSettings.sarvamModel
                "GEMINI" -> currentSettings.geminiModel
                "GROQ" -> currentSettings.groqModel
                "LOCAL_SERVER" -> currentSettings.localServerModel
                else -> currentSettings.openAiModel
            }
            val apiKey = when (currentSettings.aiProvider.uppercase()) {
                "SARVAM" -> currentSettings.sarvamApiKey
                "GROQ" -> currentSettings.groqApiKey.ifBlank { currentSettings.customApiKey }
                else -> currentSettings.customApiKey
            }

            val (success, message) = multiProviderEngine.testConnection(
                provider = currentSettings.aiProvider,
                url = url,
                model = model,
                apiKey = apiKey
            )
            isTestingConnection.value = false
            connectionTestStatus.value = message
        }
    }

    fun clearConnectionTestStatus() {
        connectionTestStatus.value = null
    }

    // Notes & Tasks Management
    fun addNote(title: String, content: String, tag: String = "GENERAL") {
        viewModelScope.launch {
            noteRepo.saveNote(title = title, content = content, tag = tag)
        }
    }

    fun saveTask(title: String, deadline: String = "", priority: String = "MEDIUM") {
        viewModelScope.launch {
            noteRepo.saveTask(title = title, deadline = deadline, priority = priority)
        }
    }

    fun toggleTaskCompletion(note: com.example.data.local.entity.NoteEntity) {
        viewModelScope.launch {
            noteRepo.toggleTaskCompletion(note)
        }
    }

    fun convertNoteToTask(note: com.example.data.local.entity.NoteEntity, deadline: String = "", priority: String = "MEDIUM") {
        viewModelScope.launch {
            noteRepo.saveTask(title = note.title.ifBlank { note.content.take(30) }, deadline = deadline, priority = priority)
        }
    }

    fun updateNote(note: com.example.data.local.entity.NoteEntity) {
        viewModelScope.launch {
            noteRepo.updateNote(note)
        }
    }

    fun deleteNote(note: com.example.data.local.entity.NoteEntity) {
        viewModelScope.launch {
            noteRepo.deleteNote(note)
        }
    }

    fun clearAllNotes() {
        viewModelScope.launch {
            noteRepo.clearAll()
        }
    }

    // Backup & Restore
    fun exportBackupJson(onResult: (String) -> Unit) {
        viewModelScope.launch {
            val json = backupMgr.generateBackupJson()
            onResult(json)
        }
    }

    fun importBackupJson(jsonString: String, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            val res = backupMgr.restoreFromJson(jsonString)
            backupRestoreStatus.value = res.message
            onResult(res.success, res.message)
        }
    }

    // Diagnostics & Live Permission Verification
    fun verifyPermissionsNow(source: String = "Manual") {
        refreshDiagnostics()
        val snapshot = _permissionSnapshot.value
        val grantedCount = snapshot.items.count { it.state == PermissionState.GRANTED }
        viewModelScope.launch {
            privacyAuditRepo.logEvent(
                "PERMISSIONS_VERIFIED",
                "Verified OS permission state ($source): $grantedCount/${snapshot.items.size} granted."
            )
        }
    }

    fun refreshDiagnostics() {
        val context = app.applicationContext
        val snapshot = NexorPermissionEngine.evaluate(
            context = context,
            dialerRoleManager = dialerRoleManager
        )
        _permissionSnapshot.value = snapshot

        val roleStatus = snapshot.dialerRoleStatus
        _dialerRoleStatus.value = roleStatus
        if (roleStatus.roleLostToOtherDialer && !lastObservedDialerLost) {
            lastObservedDialerLost = true
            viewModelScope.launch {
                privacyAuditRepo.logEvent(
                    "DIALER_ROLE_CHANGED",
                    "Default phone role changed to ${roleStatus.currentDefaultDialerPackage ?: "another dialer"}."
                )
            }
        } else if (!roleStatus.roleLostToOtherDialer) {
            lastObservedDialerLost = false
        }

        callAiController.refreshFeasibility()

        _screenControlStatus.value = app.screenControlManager.getStatus()
        _diagnostics.value = DiagnosticsReport(
            hasMicPermission = snapshot.isMicGranted,
            hasNotificationPermission = snapshot.isPostNotificationsGranted,
            hasNotificationListenerAccess = snapshot.isNotificationListenerGranted,
            isBatteryOptimizedIgnored = snapshot.isBatteryOptimizedIgnored,
            hasContactsPermission = snapshot.isContactsGranted,
            hasCallPermission = snapshot.isCallPhoneGranted,
            hasCameraPermission = snapshot.isCameraGranted,
            hasAccessibilityEnabled = snapshot.isAccessibilityEnabledInSettings || snapshot.isAccessibilityBound,
            hasReadPhoneStatePermission = snapshot.isReadPhoneStateGranted,
            hasAnswerPhoneCallsPermission = snapshot.isAnswerPhoneCallsGranted,
            isNexorDefaultDialer = roleStatus.isNexorDefaultDialer,
            lastVerifiedAtMs = snapshot.lastVerifiedAtMs,
            isNotificationListenerBound = snapshot.isNotificationListenerBound,
            isAccessibilityServiceBound = snapshot.isAccessibilityBound,
            dialerPermissionState = snapshot.itemFor(NexorPermissionEngine.PERM_DEFAULT_DIALER)?.state ?: PermissionState.NOT_GRANTED,
            notificationListenerPermissionState = snapshot.itemFor(NexorPermissionEngine.PERM_NOTIFICATION_LISTENER)?.state ?: PermissionState.NOT_GRANTED,
            accessibilityPermissionState = snapshot.itemFor(NexorPermissionEngine.PERM_ACCESSIBILITY)?.state ?: PermissionState.NOT_GRANTED,
            hasRestrictedSettingsGuideNeeded = snapshot.hasRestrictedSettingsGuideNeeded,
            hasDeviceAdminLock = snapshot.isDeviceAdminGranted,
            hasBluetoothConnectPermission = snapshot.isBluetoothConnectGranted
        )
    }

    fun createPermissionSettingsIntent(itemId: String): Intent =
        NexorPermissionEngine.createSettingsIntentForItem(app.applicationContext, itemId, dialerRoleManager)

    fun createAppInfoSettingsIntent(): Intent =
        NexorPermissionEngine.createAppInfoSettingsIntent(app.applicationContext)

    fun createNotificationListenerSettingsIntent(): Intent =
        NexorPermissionEngine.createNotificationListenerSettingsIntent(app.applicationContext)

    fun createAccessibilitySettingsIntent(): Intent =
        NexorPermissionEngine.createAccessibilitySettingsIntent(app.applicationContext)

    // ==========================================
    // Gemma 3 1B LiteRT-LM Model Operations
    // ==========================================

    fun refreshModelStatus() {
        viewModelScope.launch(Dispatchers.IO) {
            val preferred = settings.value.offlineModelPath
            val existing = liteRtLmEngine.findExistingModelFile(preferred)
            if (existing != null) {
                val sha = liteRtLmEngine.lastVerifiedSha256 ?: try { LiteRtLmEngine.calculateSha256(existing) } catch (_: Exception) { null }
                val isOfficialMatched = sha?.equals(LiteRtLmEngine.OFFICIAL_SHA256, ignoreCase = true) == true
                withContext(Dispatchers.Main) {
                    _modelImportState.value = _modelImportState.value.copy(
                        modelState = liteRtLmEngine.currentState,
                        modelVerificationStatus = liteRtLmEngine.modelVerificationStatus,
                        modelFileName = existing.name,
                        modelFileSizeBytes = existing.length(),
                        modelFilePath = existing.canonicalPath,
                        modelSha256 = sha,
                        isOfficialHashMatched = isOfficialMatched,
                        modelInfoSummary = liteRtLmEngine.lastModelInfoSummary,
                        technicalDetails = liteRtLmEngine.lastDiagnosticTrace,
                        errorMessage = liteRtLmEngine.lastError,
                        rawNativeError = liteRtLmEngine.lastRawError
                    )
                }
            } else {
                withContext(Dispatchers.Main) {
                    _modelImportState.value = _modelImportState.value.copy(
                        modelState = LiteRtLmEngine.State.UNINITIALIZED,
                        modelVerificationStatus = LiteRtLmEngine.ModelVerificationStatus.NOT_FOUND,
                        modelFileName = null,
                        modelFileSizeBytes = 0L,
                        modelFilePath = null,
                        modelSha256 = null,
                        isOfficialHashMatched = false
                    )
                }
            }
        }
    }

    fun revalidateModel(file: File? = null) {
        val preferred = settings.value.offlineModelPath
        val target = file ?: liteRtLmEngine.findExistingModelFile(preferred)
        if (target == null) {
            _modelImportState.value = _modelImportState.value.copy(
                modelVerificationStatus = LiteRtLmEngine.ModelVerificationStatus.NOT_FOUND,
                errorMessage = "No model file found in private storage to revalidate."
            )
            return
        }

        viewModelScope.launch {
            _modelImportState.value = _modelImportState.value.copy(
                statusMessage = "Revalidating ${target.name} (SHA-256 & ModelInfo)...",
                errorMessage = null,
                technicalDetails = null
            )
            val status = liteRtLmEngine.revalidateModel(target)
            val sha = liteRtLmEngine.lastVerifiedSha256
            val isOfficial = sha?.equals(LiteRtLmEngine.OFFICIAL_SHA256, ignoreCase = true) == true

            _modelImportState.value = _modelImportState.value.copy(
                modelVerificationStatus = status,
                modelFileName = target.name,
                modelFileSizeBytes = target.length(),
                modelFilePath = target.canonicalPath,
                modelSha256 = sha,
                isOfficialHashMatched = isOfficial,
                modelInfoSummary = liteRtLmEngine.lastModelInfoSummary,
                technicalDetails = liteRtLmEngine.lastDiagnosticTrace,
                rawNativeError = liteRtLmEngine.lastRawError,
                errorMessage = liteRtLmEngine.lastError,
                statusMessage = when (status) {
                    LiteRtLmEngine.ModelVerificationStatus.VERIFIED -> "Model verified! SHA-256 and FlatBuffer ModelInfo match official release."
                    LiteRtLmEngine.ModelVerificationStatus.HASH_MISMATCH -> "Checksum mismatch: File differs from official release (584,417,280 bytes)."
                    LiteRtLmEngine.ModelVerificationStatus.INVALID_CONTAINER -> "Invalid FlatBuffer container or LlmMetadata schema mismatch."
                    LiteRtLmEngine.ModelVerificationStatus.RUNTIME_INCOMPATIBLE -> "Runtime version incompatibility."
                    LiteRtLmEngine.ModelVerificationStatus.READY -> "Model is verified and engine is READY for inference."
                    else -> "Revalidation completed."
                }
            )
        }
    }

    fun initializeLocalModel(file: File? = null) {
        val preferred = settings.value.offlineModelPath
        val target = file ?: liteRtLmEngine.findExistingModelFile(preferred)
        if (target == null) {
            _modelImportState.value = _modelImportState.value.copy(
                errorMessage = "No .litertlm model file found in private storage (/data/user/0/com.aistudio.nexor.nrgp/files/models/). Please import a model first."
            )
            return
        }
        viewModelScope.launch {
            _modelImportState.value = _modelImportState.value.copy(
                modelState = LiteRtLmEngine.State.INITIALIZING,
                statusMessage = "Loading ${target.name} (${target.length() / (1024 * 1024)} MB) into LiteRT-LM runtime...",
                errorMessage = null,
                technicalDetails = null
            )
            val result = liteRtLmEngine.initialize(target)
            val isOfficial = liteRtLmEngine.lastVerifiedSha256?.equals(LiteRtLmEngine.OFFICIAL_SHA256, ignoreCase = true) == true

            if (result.isSuccess) {
                _modelImportState.value = _modelImportState.value.copy(
                    modelState = LiteRtLmEngine.State.READY,
                    modelVerificationStatus = LiteRtLmEngine.ModelVerificationStatus.READY,
                    modelFileName = target.name,
                    modelFileSizeBytes = target.length(),
                    modelFilePath = target.canonicalPath,
                    modelSha256 = liteRtLmEngine.lastVerifiedSha256,
                    isOfficialHashMatched = isOfficial,
                    modelInfoSummary = liteRtLmEngine.lastModelInfoSummary,
                    statusMessage = "Gemma 3 model verified & active. 100% on-device private inference ready.",
                    errorMessage = null,
                    technicalDetails = null,
                    rawNativeError = null
                )
            } else {
                _modelImportState.value = _modelImportState.value.copy(
                    modelState = LiteRtLmEngine.State.ERROR,
                    modelVerificationStatus = liteRtLmEngine.modelVerificationStatus,
                    statusMessage = "Failed to load model",
                    modelFileName = target.name,
                    modelFileSizeBytes = target.length(),
                    modelFilePath = target.canonicalPath,
                    modelSha256 = liteRtLmEngine.lastVerifiedSha256,
                    isOfficialHashMatched = isOfficial,
                    modelInfoSummary = liteRtLmEngine.lastModelInfoSummary,
                    technicalDetails = liteRtLmEngine.lastDiagnosticTrace,
                    rawNativeError = liteRtLmEngine.lastRawError,
                    errorMessage = result.exceptionOrNull()?.localizedMessage ?: "Unknown load error"
                )
            }
        }
    }

    fun importModelFromUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val contentResolver = app.contentResolver
            var displayName = "gemma3-1b-it-int4.litertlm"
            var sourceFileSize = 0L

            try {
                contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIndex != -1) {
                            displayName = cursor.getString(nameIndex) ?: displayName
                        }
                        if (sizeIndex != -1) {
                            sourceFileSize = cursor.getLong(sizeIndex)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w("NexorViewModel", "Could not query URI metadata: ${e.message}")
            }

            // Validate extension
            if (!displayName.endsWith(".litertlm", ignoreCase = true)) {
                withContext(Dispatchers.Main) {
                    _modelImportState.value = _modelImportState.value.copy(
                        errorMessage = "Selected file \"$displayName\" is not a valid LiteRT-LM model. Please select a .litertlm file (e.g., gemma3-1b-it-int4.litertlm)."
                    )
                }
                return@launch
            }

            // Check storage capacity before starting copy
            if (sourceFileSize > 0) {
                val storageCheck = liteRtLmEngine.checkStorageAvailable(sourceFileSize + (50 * 1024 * 1024L))
                if (storageCheck.isFailure) {
                    val err = storageCheck.exceptionOrNull()?.localizedMessage ?: "Insufficient storage on device"
                    withContext(Dispatchers.Main) {
                        _modelImportState.value = _modelImportState.value.copy(
                            isImporting = false,
                            errorMessage = err,
                            statusMessage = "Import failed: Insufficient storage"
                        )
                    }
                    return@launch
                }
            }

            val sourceUriStr = uri.toString()
            val modelsDir = liteRtLmEngine.getModelsDirectory()
            val targetFile = File(modelsDir, displayName)
            val tempFile = File(modelsDir, "$displayName.tmp")

            withContext(Dispatchers.Main) {
                _modelImportState.value = _modelImportState.value.copy(
                    isImporting = true,
                    importProgress = 0f,
                    bytesCopied = 0L,
                    totalBytes = sourceFileSize,
                    sourceUri = sourceUriStr,
                    sourceFileSizeBytes = sourceFileSize,
                    modelFileName = displayName,
                    modelFilePath = targetFile.canonicalPath,
                    statusMessage = "Streaming $displayName into secure staging area...",
                    errorMessage = null,
                    technicalDetails = null
                )
            }

            try {
                if (tempFile.exists()) tempFile.delete()

                var sourceSha256 = ""
                contentResolver.openInputStream(uri)?.use { inputStream ->
                    FileOutputStream(tempFile).use { outputStream ->
                        val digest = java.security.MessageDigest.getInstance("SHA-256")
                        val buffer = ByteArray(256 * 1024) // 256 KB buffer for high copy throughput
                        var bytesRead: Int
                        var totalCopied = 0L
                        var lastReportTime = System.currentTimeMillis()

                        while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                            outputStream.write(buffer, 0, bytesRead)
                            digest.update(buffer, 0, bytesRead)
                            totalCopied += bytesRead

                            val now = System.currentTimeMillis()
                            if (now - lastReportTime > 150) {
                                lastReportTime = now
                                val progress = if (sourceFileSize > 0) totalCopied.toFloat() / sourceFileSize else 0f
                                withContext(Dispatchers.Main) {
                                    _modelImportState.value = _modelImportState.value.copy(
                                        importProgress = progress.coerceIn(0f, 1f),
                                        bytesCopied = totalCopied,
                                        totalBytes = sourceFileSize,
                                        statusMessage = "Streaming: ${totalCopied / (1024 * 1024)} MB" +
                                                if (sourceFileSize > 0) " / ${sourceFileSize / (1024 * 1024)} MB (${(progress * 100).toInt()}%)" else ""
                                    )
                                }
                            }
                        }
                        outputStream.flush()
                        try {
                            outputStream.fd.sync()
                        } catch (ignored: Exception) {}
                        sourceSha256 = digest.digest().joinToString("") { "%02x".format(it) }
                    }
                } ?: throw IllegalStateException("Could not open input stream from source URI: $uri")

                // Verify file size threshold
                if (tempFile.length() < LiteRtLmEngine.MIN_MODEL_SIZE_BYTES) {
                    val sizeMb = tempFile.length() / (1024 * 1024)
                    tempFile.delete()
                    throw IllegalStateException("Imported file is incomplete ($sizeMb MB). Gemma 3 1B INT4 is expected to be ~557 MB (584,417,280 bytes).")
                }

                // Compute destination SHA-256 from the written file on disk independently
                val destSha256 = LiteRtLmEngine.calculateSha256(tempFile)
                val isHashMatched = (sourceSha256 == destSha256) && (sourceFileSize == 0L || sourceFileSize == tempFile.length())
                if (!isHashMatched) {
                    val err = "Hash verification failed: Source ($sourceFileSize bytes, SHA-256: ${sourceSha256.take(16)}...) does not match destination (${tempFile.length()} bytes, SHA-256: ${destSha256.take(16)}...)."
                    tempFile.delete()
                    throw IllegalStateException(err)
                }

                val isOfficialMatched = destSha256.equals(LiteRtLmEngine.OFFICIAL_SHA256, ignoreCase = true)

                // Atomic replacement to final targetFile
                if (targetFile.exists()) {
                    targetFile.delete()
                }
                if (!tempFile.renameTo(targetFile)) {
                    throw IllegalStateException("Failed to move imported model file into private storage destination: ${targetFile.absolutePath}")
                }

                // Update settings to remember model name & path and switch to OFFLINE_GEMMA
                prefsRepo.updateOfflineModelConfig(targetFile.name, targetFile.canonicalPath)
                prefsRepo.updateAiProvider("OFFLINE_GEMMA")

                withContext(Dispatchers.Main) {
                    _modelImportState.value = _modelImportState.value.copy(
                        isImporting = false,
                        importProgress = 1f,
                        bytesCopied = targetFile.length(),
                        totalBytes = targetFile.length(),
                        modelFileName = targetFile.name,
                        modelFileSizeBytes = targetFile.length(),
                        modelFilePath = targetFile.canonicalPath,
                        modelSha256 = destSha256,
                        sourceSha256 = sourceSha256,
                        isHashMatched = true,
                        isOfficialHashMatched = isOfficialMatched,
                        statusMessage = "Copy verified (${targetFile.length() / (1024 * 1024)} MB). Initializing Gemma 3 engine..."
                    )
                }

                // Initialize model asynchronously - preserve targetFile
                val initResult = liteRtLmEngine.initialize(targetFile)
                if (initResult.isFailure) {
                    val err = initResult.exceptionOrNull()?.localizedMessage ?: "Engine initialization failed"
                    withContext(Dispatchers.Main) {
                        _modelImportState.value = _modelImportState.value.copy(
                            modelState = LiteRtLmEngine.State.ERROR,
                            modelVerificationStatus = liteRtLmEngine.modelVerificationStatus,
                            modelFileName = targetFile.name,
                            modelFileSizeBytes = targetFile.length(),
                            modelFilePath = targetFile.canonicalPath,
                            modelSha256 = destSha256,
                            sourceSha256 = sourceSha256,
                            isHashMatched = true,
                            isOfficialHashMatched = isOfficialMatched,
                            modelInfoSummary = liteRtLmEngine.lastModelInfoSummary,
                            technicalDetails = liteRtLmEngine.lastDiagnosticTrace,
                            rawNativeError = liteRtLmEngine.lastRawError,
                            statusMessage = "Initialization failed",
                            errorMessage = err
                        )
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        _modelImportState.value = _modelImportState.value.copy(
                            modelState = LiteRtLmEngine.State.READY,
                            modelVerificationStatus = LiteRtLmEngine.ModelVerificationStatus.READY,
                            modelFileName = targetFile.name,
                            modelFileSizeBytes = targetFile.length(),
                            modelFilePath = targetFile.canonicalPath,
                            modelSha256 = destSha256,
                            sourceSha256 = sourceSha256,
                            isHashMatched = true,
                            isOfficialHashMatched = isOfficialMatched,
                            modelInfoSummary = liteRtLmEngine.lastModelInfoSummary,
                            technicalDetails = null,
                            rawNativeError = null,
                            statusMessage = "Gemma 3 1B model loaded & verified (100% on-device). Ready for offline AI.",
                            errorMessage = null
                        )
                    }
                }

            } catch (e: Exception) {
                if (tempFile.exists()) tempFile.delete()
                withContext(Dispatchers.Main) {
                    _modelImportState.value = _modelImportState.value.copy(
                        isImporting = false,
                        errorMessage = "Import failed: ${e.localizedMessage ?: "Unknown I/O error"}",
                        statusMessage = "Import failed",
                        technicalDetails = Log.getStackTraceString(e)
                    )
                }
            }
        }
    }

    fun testLocalModel(testPrompt: String = LiteRtLmEngine.TEST_INFERENCE_PROMPT) {
        if (liteRtLmEngine.currentState != LiteRtLmEngine.State.READY) {
            _modelImportState.value = _modelImportState.value.copy(
                errorMessage = "Gemma 3 engine is not ready. Please initialize the model first."
            )
            return
        }

        viewModelScope.launch {
            _modelImportState.value = _modelImportState.value.copy(
                isTesting = true,
                testResponse = null,
                errorMessage = null
            )
            val startTime = System.currentTimeMillis()
            try {
                val response = withContext(Dispatchers.IO) {
                    liteRtLmEngine.generateResponse(testPrompt)
                }
                val durationMs = System.currentTimeMillis() - startTime
                val sha = liteRtLmEngine.lastVerifiedSha256?.take(12) ?: "verified"
                _modelImportState.value = _modelImportState.value.copy(
                    isTesting = false,
                    testResponse = "$response\n\n⚡ On-Device CPU Inference: ${durationMs}ms | SHA-256: $sha… | Zero Cloud Fallback"
                )
            } catch (e: Exception) {
                _modelImportState.value = _modelImportState.value.copy(
                    isTesting = false,
                    errorMessage = "Inference test error: ${e.localizedMessage ?: e.javaClass.simpleName}"
                )
            }
        }
    }

    fun deleteLocalModel() {
        viewModelScope.launch(Dispatchers.IO) {
            liteRtLmEngine.close()
            val file = liteRtLmEngine.findExistingModelFile()
            if (file != null && file.exists()) {
                file.delete()
            }
            prefsRepo.updateOfflineModelConfig("gemma3-1b-it-int4.litertlm", "")
            withContext(Dispatchers.Main) {
                _modelImportState.value = ModelImportUiState(
                    statusMessage = "Model deleted from private storage."
                )
            }
        }
    }

    // Approval Autonomy & Draft Editing
    fun modifyPendingActionDraft(newRecipient: String, newMessage: String) {
        orchestrator.modifyPendingActionDraft(newRecipient, newMessage)
    }

    fun updateContinuousConversationEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.updateContinuousConversationEnabled(enabled)
        }
    }

    // Voice & Settings Controls
    fun updateSentencePauseMs(pauseMs: Long) {
        viewModelScope.launch { prefsRepo.updateSentencePauseMs(pauseMs) }
    }

    fun updatePreferredResponseLanguage(lang: String) {
        viewModelScope.launch { prefsRepo.updatePreferredResponseLanguage(lang) }
    }

    fun updateResponseStyle(style: String) {
        viewModelScope.launch {
            prefsRepo.updateResponseStyle(style)
            privacyAuditRepo.logEvent("RESPONSE_STYLE_UPDATED", "Updated spoken response style to $style")
        }
    }

    fun buildBatteryOptimizationIntent(): Intent {
        val pkg = app.packageName
        return Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:$pkg")
        }
    }

    fun updateTtsVoiceName(voiceName: String) {
        viewModelScope.launch { 
            prefsRepo.updateTtsVoiceName(voiceName)
            orchestrator.ttsManager?.setVoice(voiceName.ifBlank { null })
            privacyAuditRepo?.logEvent("TTS_VOICE_UPDATED", "Updated Android TTS voice preference to $voiceName")
        }
    }

    fun getAvailableAndroidVoices(): List<android.speech.tts.Voice> {
        return orchestrator.ttsManager?.getAvailableVoices() ?: emptyList()
    }

    fun updateTtsProvider(provider: String) {
        viewModelScope.launch {
            prefsRepo.updateTtsProvider(provider)
            privacyAuditRepo.logEvent("TTS_PROVIDER_UPDATED", "Switched voice synthesis engine to $provider")
        }
    }

    fun updateElevenLabsBackendUrl(url: String) {
        viewModelScope.launch {
            prefsRepo.updateElevenLabsBackendUrl(url)
            elevenLabsTestResult.value = null
            privacyAuditRepo.logEvent("ELEVENLABS_PROXY_UPDATED", "Updated secure ElevenLabs backend proxy URL")
        }
    }

    fun updateElevenLabsVoiceId(voiceId: String) {
        viewModelScope.launch {
            prefsRepo.updateElevenLabsVoiceId(voiceId)
            elevenLabsTestResult.value = null
            privacyAuditRepo.logEvent("ELEVENLABS_VOICE_UPDATED", "Updated ElevenLabs Voice ID preference")
        }
    }

    fun updateElevenLabsModelId(modelId: String) {
        viewModelScope.launch {
            prefsRepo.updateElevenLabsModelId(modelId)
        }
    }

    fun clearElevenLabsTestStatus() {
        elevenLabsTestResult.value = null
    }

    fun testElevenLabsVoiceConnection(
        customBackendUrl: String? = null,
        customModelId: String? = null,
        customVoiceId: String? = null
    ) {
        viewModelScope.launch {
            isTestingElevenLabs.value = true
            val currentSettings = settings.value
            val targetUrl = customBackendUrl?.trim() ?: currentSettings.elevenLabsBackendUrl
            val targetModel = customModelId?.trim()?.ifBlank { currentSettings.elevenLabsModelId }
                ?: currentSettings.elevenLabsModelId
            val targetVoice = customVoiceId?.trim()?.ifBlank { currentSettings.elevenLabsVoiceId }
                ?: currentSettings.elevenLabsVoiceId

            val result = orchestrator.elevenLabsTts.testVoiceConnection(
                backendUrl = targetUrl,
                modelId = targetModel,
                voiceId = targetVoice
            )
            elevenLabsTestResult.value = result
            isTestingElevenLabs.value = false
            privacyAuditRepo.logEvent(
                "ELEVENLABS_VOICE_TEST",
                "Voice ${ElevenLabsTtsEngine.resolveVoiceId(targetVoice)} test success=${result.success}: ${result.message}"
            )
        }
    }

    fun updateAutoSpeakResponse(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.updateAutoSpeakResponse(enabled) }
    }

    fun updateSpokenResponseEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.updateSpokenResponseEnabled(enabled) }
    }

    fun updateGroqConfig(apiKey: String, model: String) {
        viewModelScope.launch { prefsRepo.updateGroqConfig(apiKey, model) }
    }

    fun updateCustomApiKey(key: String) {
        viewModelScope.launch { prefsRepo.updateCustomApiKey(key) }
    }

    fun previewVoice(
        sampleText: String = "Hello! Main NEXOR hoon, your personal AI assistant. How can I help you today?"
    ) {
        orchestrator.replayMessage(sampleText)
    }

    fun pauseSpeaking() {
        orchestrator.pauseSpeaking()
    }

    fun resumeSpeaking() {
        orchestrator.resumeSpeaking()
    }

    fun interruptAndListen() {
        orchestrator.interruptSpeakingAndListen()
    }

    fun stopSpeaking() {
        orchestrator.stopSpeaking()
    }

    fun replayLastResponse() {
        orchestrator.replayLastResponse()
    }

    fun replayMessage(text: String) {
        orchestrator.replayMessage(text)
    }

    fun updateConversationMemoryEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.updateConversationMemoryEnabled(enabled)
        }
    }

    fun clearConversationHistory() {
        viewModelScope.launch {
            chatRepo.clearHistory()
            privacyAuditRepo.logEvent("CHAT_CLEARED", "User cleared local conversation history.")
        }
    }

    fun updateDarkTheme(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.updateDarkTheme(enabled)
        }
    }

    fun clearAllNotifications() {
        viewModelScope.launch {
            notifRepo.clearAll()
            privacyAuditRepo.logEvent("NOTIFICATIONS_CLEARED", "User cleared cached notification records.")
        }
    }

    fun clearAllCredentials() {
        viewModelScope.launch {
            prefsRepo.clearAllCredentials()
            privacyAuditRepo.logEvent("CREDENTIALS_CLEARED", "User wiped encrypted API keys and PIN from DataStore.")
        }
    }

    fun logPrivacyExport(detail: String) {
        viewModelScope.launch {
            privacyAuditRepo.logEvent("DATA_EXPORTED", detail)
        }
    }

    // ==========================================
    // Default Dialer & AI Call Assistant Controls
    // ==========================================

    fun refreshDialerRoleStatus() {
        refreshDiagnostics()
    }

    fun createRequestDefaultDialerIntent(): Intent? = dialerRoleManager.createRequestDefaultDialerIntent()

    fun createDefaultAppsSettingsIntent(): Intent = dialerRoleManager.createDefaultAppsSettingsIntent()

    fun placeOutgoingCall(rawNumber: String): Pair<Boolean, String> = callManager.placeOutgoingCall(rawNumber)

    fun updateAskBeforeAnsweringCalls(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.updateApprovalPolicyPreferences(askBeforeAnsweringCalls = enabled) }
    }

    fun updateAskBeforeMakingCalls(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.updateApprovalPolicyPreferences(askBeforeMakingCalls = enabled) }
    }

    fun updateConfirmMediumRiskSettings(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.updateApprovalPolicyPreferences(confirmMediumRiskSettings = enabled) }
    }

    fun updateConfirmCalendarWrites(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.updateApprovalPolicyPreferences(confirmCalendarWrites = enabled) }
    }

    fun updateAllowAccessibilityUiActions(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.updateApprovalPolicyPreferences(allowAccessibilityUiActions = enabled) }
    }

    fun updateDefaultSimSlot(slot: String) {
        viewModelScope.launch { prefsRepo.updatePhoneSettings(defaultSimSlot = slot) }
    }

    fun updateCallDisplayMode(mode: String) {
        viewModelScope.launch { prefsRepo.updatePhoneSettings(callDisplayMode = mode) }
    }

    fun updateContactDisplayMode(mode: String) {
        viewModelScope.launch { prefsRepo.updatePhoneSettings(contactDisplayMode = mode) }
    }

    fun updateKeepCallHistory(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.updatePhoneSettings(keepCallHistory = enabled) }
    }

    fun updateShowMissedCalls(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.updatePhoneSettings(showMissedCalls = enabled) }
    }

    fun updateVibrateOnCall(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.updatePhoneSettings(vibrateOnCall = enabled) }
    }

    fun updateAiCallAssistantEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.updateAiCallAssistantEnabled(enabled)
            privacyAuditRepo.logEvent(
                "CALL_ASSISTANT_TOGGLE",
                "User set AI Call Assistant Master Switch to ${if (enabled) "ON" else "OFF"} (auto-answer permanently disabled)."
            )
        }
    }

    fun updateAiCallLanguage(lang: String) {
        viewModelScope.launch { prefsRepo.updateAiCallLanguage(lang) }
    }

    fun updateAiCallCloudProcessingAllowed(allowed: Boolean) {
        viewModelScope.launch {
            prefsRepo.updateAiCallCloudProcessingAllowed(allowed)
            privacyAuditRepo.logEvent(
                "CALL_CLOUD_CONSENT",
                "AI Call Assistant cloud processing permission set to $allowed."
            )
        }
    }

    fun updateAiCallSaveSummariesEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.updateAiCallSaveSummariesEnabled(enabled) }
    }

    fun updateAiCallStoreTranscriptsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.updateAiCallStoreTranscriptsEnabled(enabled) }
    }

    fun saveManualCallNoteSummary(
        callerLabel: String,
        rawPhoneNumber: String,
        direction: String,
        durationSeconds: Long,
        noteText: String
    ) {
        if (noteText.isBlank()) return
        viewModelScope.launch {
            callSummaryRepo.saveCallSummary(
                callId = "manual_${System.currentTimeMillis()}",
                callerLabel = callerLabel,
                rawPhoneNumber = rawPhoneNumber,
                callDirection = direction,
                durationSeconds = durationSeconds,
                aiAssisted = false,
                summaryText = "Manual call note (No AI call audio recorded)",
                notesText = noteText
            )
        }
    }

    fun deleteCallSummary(id: Long) {
        viewModelScope.launch {
            callSummaryRepo.deleteSummary(id)
        }
    }

    fun clearAllCallSummaries() {
        viewModelScope.launch {
            callSummaryRepo.clearAll()
            privacyAuditRepo.logEvent("CALL_SUMMARIES_CLEARED", "User deleted all local encrypted call summaries.")
        }
    }

    // ==========================================
    // AI Call Receptionist & VoIP/SIP Controls
    // ==========================================

    private val _sipTestStatus = MutableStateFlow<String?>(null)
    val sipTestStatus: StateFlow<String?> = _sipTestStatus.asStateFlow()

    fun launchVoipReceptionistSession(callerName: String, phoneNumber: String) {
        app.callReceptionistController.launchVoipReceptionistIncomingSession(
            callerName = callerName.trim(),
            phoneNumber = phoneNumber.trim()
        )
    }

    fun receptionistAnswerMyself(callId: String? = null) {
        app.callReceptionistController.onOwnerChooseAnswerMyself(callId)
    }

    fun receptionistNexorHandle(callId: String? = null) {
        app.callReceptionistController.onOwnerChooseNexorHandle(callId)
    }

    fun receptionistDecline(callId: String? = null) {
        app.callReceptionistController.onOwnerChooseDecline(callId)
    }

    fun receptionistSubmitCallerSpeech(utterance: String) {
        app.callReceptionistController.onCallerSpeechTurn(utterance)
    }

    fun receptionistEndCurrentCall() {
        val activeId = app.callReceptionistController.uiState.value.activeCallId
        val disconnected = callManager.disconnectCall(activeId)
        if (!disconnected) {
            app.callReceptionistController.endCallAndPrepareBossReport()
        }
    }

    fun receptionistBossReportDecision(readAloud: Boolean) {
        app.callReceptionistController.onBossReportDecision(readAloud)
    }

    fun playCallSummaryAloud(record: CallSummaryEntity) {
        app.callReceptionistController.playSavedNoteAloud(record)
    }

    fun stopSpeakingCallNote() {
        app.callReceptionistController.stopSpeakingNote()
    }

    fun resetReceptionistIdle() {
        app.callReceptionistController.resetToIdle()
    }

    fun updateCallSummaryNote(
        id: Long,
        callerLabel: String,
        reasonForCalling: String,
        summaryText: String,
        followUpActions: String,
        datesAndDeadlines: String,
        urgency: String,
        notesText: String
    ) {
        viewModelScope.launch {
            callSummaryRepo.updateCallSummaryNote(
                id = id,
                callerLabel = callerLabel,
                reasonForCalling = reasonForCalling,
                summaryText = summaryText,
                followUpActions = followUpActions,
                datesAndDeadlines = datesAndDeadlines,
                urgency = urgency,
                notesText = notesText
            )
            privacyAuditRepo.logEvent("RECEPTIONIST_NOTE_EDITED", "Boss edited call note #$id.")
        }
    }

    fun wipeCallRecordTranscript(id: Long) {
        viewModelScope.launch {
            callSummaryRepo.wipeTranscriptForRecord(id)
            privacyAuditRepo.logEvent("TRANSCRIPT_WIPED", "Boss wiped transcript for call note #$id.")
        }
    }

    fun updateReceptionistConfig(
        ownerName: String? = null,
        voiceAnnouncementEnabled: Boolean? = null,
        voipSipEnabled: Boolean? = null,
        voipSipServer: String? = null,
        voipSipPort: Int? = null,
        voipSipTransport: String? = null,
        voipSipUsername: String? = null,
        voipSipPassword: String? = null,
        voipStunServer: String? = null,
        sipAnswerPolicy: String? = null,
        sipApprovedCallersCsv: String? = null,
        activeCallScriptProfile: String? = null
    ) {
        viewModelScope.launch {
            prefsRepo.updateReceptionistConfig(
                ownerName = ownerName,
                voiceAnnouncementEnabled = voiceAnnouncementEnabled,
                voipSipEnabled = voipSipEnabled,
                voipSipServer = voipSipServer,
                voipSipPort = voipSipPort,
                voipSipTransport = voipSipTransport,
                voipSipUsername = voipSipUsername,
                voipSipPassword = voipSipPassword,
                voipStunServer = voipStunServer,
                sipAnswerPolicy = sipAnswerPolicy,
                sipApprovedCallersCsv = sipApprovedCallersCsv,
                activeCallScriptProfile = activeCallScriptProfile
            )
        }
    }

    fun testSipReachability(
        server: String,
        port: Int,
        username: String,
        password: String,
        transport: SipTransportProtocol = SipTransportProtocol.UDP,
        stunServer: String = "stun.l.google.com:19302"
    ) {
        _sipTestStatus.value = "Probing SIP & STUN endpoints…"
        viewModelScope.launch(Dispatchers.IO) {
            val (_, msg) = app.voipReceptionistAudioBridge.probeSipServerReachability(
                SipAccountConfig(
                    server = server,
                    port = port,
                    transport = transport,
                    username = username,
                    password = password,
                    stunServer = stunServer
                )
            )
            _sipTestStatus.value = msg
        }
    }

    fun registerSipEngine(config: SipAccountConfig) {
        _sipTestStatus.value = "Registering SIP (${config.transport.name}) with ${config.server}:${config.port}…"
        viewModelScope.launch(Dispatchers.IO) {
            val (_, msg) = app.voipReceptionistAudioBridge.registerSipWithEngine(
                config = config,
                scope = viewModelScope,
                onIncomingSipInvite = { sipSession ->
                    app.callReceptionistController.launchVoipReceptionistIncomingSession(
                        callerName = sipSession.remoteDisplayName,
                        phoneNumber = sipSession.remoteUri
                    )
                },
                onRemoteBye = { _ ->
                    app.callReceptionistController.endCallAndPrepareBossReport()
                }
            )
            _sipTestStatus.value = msg
            privacyAuditRepo.logEvent("SIP_REGISTRATION_ATTEMPT", "SIP registration executed (${config.transport.name} ${config.server}:${config.port}).")
        }
    }

    fun unregisterSipEngine() {
        viewModelScope.launch(Dispatchers.IO) {
            app.voipReceptionistAudioBridge.unregisterSip()
            _sipTestStatus.value = "SIP endpoint unregistered cleanly."
        }
    }

    // Boss Live Call Intervention Controls (Part 12)
    fun bossLetNexorContinue() {
        app.callReceptionistController.onBossInterruptLetNexorContinue()
    }

    fun bossHoldCaller(hold: Boolean) {
        app.callReceptionistController.onBossHoldCaller(hold)
    }

    fun bossTransferCall(target: String) {
        app.callReceptionistController.onBossTransferCall(target)
    }

    fun bossAskCallerWhatHappened() {
        app.callReceptionistController.onBossAskCallerWhatHappened()
    }

    // Call Script Center (Part 11)
    fun saveCallScriptTemplate(template: CallScriptTemplate) {
        viewModelScope.launch(Dispatchers.IO) {
            app.callScriptRepository.saveTemplate(template)
            privacyAuditRepo.logEvent("CALL_SCRIPT_SAVED", "Saved ${template.profileDisplayName} AI Call Script.")
        }
    }

    fun restoreDefaultCallScript(profile: CallScriptProfile, language: String = "AUTO") {
        viewModelScope.launch(Dispatchers.IO) {
            app.callScriptRepository.restoreDefaults(profile, language)
            privacyAuditRepo.logEvent("CALL_SCRIPT_RESET", "Restored default ${profile.displayName} call script.")
        }
    }

    fun switchCallScriptProfile(profile: CallScriptProfile) {
        updateReceptionistConfig(activeCallScriptProfile = profile.id)
    }

    // ==========================================
    // Real-Time Notification Assistant Controls
    // ==========================================

    fun updateNotificationAssistantSettings(
        approvedPackagesCsv: String? = null,
        realTimeVoiceAnnounce: Boolean? = null,
        readOnLockscreen: Boolean? = null,
        respectDnd: Boolean? = null,
        confirmSensitiveReplies: Boolean? = null
    ) {
        viewModelScope.launch {
            prefsRepo.updateNotificationAssistantSettings(
                approvedPackagesCsv = approvedPackagesCsv,
                realTimeVoiceAnnounce = realTimeVoiceAnnounce,
                readOnLockscreen = readOnLockscreen,
                respectDnd = respectDnd,
                confirmSensitiveReplies = confirmSensitiveReplies
            )
            privacyAuditRepo.logEvent(
                "NOTIF_ASSISTANT_SETTINGS",
                "Updated real-time notification assistant privacy/app settings."
            )
        }
    }

    // ==========================================
    // Local Music Player Controls (Media3 ExoPlayer)
    // ==========================================

    private val _musicActionMessage = MutableStateFlow<String?>(null)
    val musicActionMessage: StateFlow<String?> = _musicActionMessage.asStateFlow()

    fun refreshMusicLibrary() {
        viewModelScope.launch {
            musicController.refreshLibrary()
            refreshDiagnostics()
        }
    }

    fun addPickedAudioUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val count = musicController.addPickedAudioUris(uris)
            _musicActionMessage.value = if (count > 0) {
                "Loaded $count audio file${if (count == 1) "" else "s"} into NEXOR Music Player."
            } else {
                "Selected audio files are already in your NEXOR queue."
            }
        }
    }

    fun playMusicByQuery(query: String) {
        viewModelScope.launch {
            val (_, msg) = musicController.playByQuery(query)
            _musicActionMessage.value = msg
        }
    }

    fun playMusicTrack(track: LocalAudioTrack) {
        viewModelScope.launch {
            val (_, msg) = musicController.playTrack(track)
            _musicActionMessage.value = msg
        }
    }

    fun controlMusic(command: String) {
        val (_, msg) = musicController.controlPlayback(command)
        _musicActionMessage.value = msg
    }

    fun clearMusicActionMessage() {
        _musicActionMessage.value = null
    }

    // YouTube Embedded IFrame Controls (Part 6)
    fun playYouTubeQuery(query: String) {
        viewModelScope.launch {
            val (_, msg) = app.youTubeIframeController.resolveAndPrepareVideo(query)
            _musicActionMessage.value = msg
        }
    }

    fun controlYouTube(command: String) {
        when (command.uppercase()) {
            "PLAY" -> app.youTubeIframeController.playVideo()
            "PAUSE" -> app.youTubeIframeController.pauseVideo()
            "STOP", "CLOSE" -> app.youTubeIframeController.stopAndClose()
        }
    }

    // Compliant Screen Lock / Wake / Unlock Assist Controls (Part 5)
    fun lockDeviceScreen() {
        val outcome = app.screenControlManager.lockScreen()
        outcome.needsUserSetupIntent?.let { setupIntent ->
            try {
                app.applicationContext.startActivity(setupIntent)
            } catch (_: Exception) {
            }
        }
        _screenControlStatus.value = app.screenControlManager.getStatus()
        _screenActionMessage.value = outcome.message
    }

    fun wakeDeviceScreen() {
        val outcome = app.screenControlManager.wakeScreen()
        _screenControlStatus.value = app.screenControlManager.getStatus()
        _screenActionMessage.value = outcome.message
    }

    fun unlockDeviceAssist(activity: Activity?) {
        val outcome = app.screenControlManager.requestUnlockAssist(activity) { _, msg ->
            _screenActionMessage.value = msg
            _screenControlStatus.value = app.screenControlManager.getStatus()
        }
        _screenActionMessage.value = outcome.message
    }

    fun clearScreenActionMessage() {
        _screenActionMessage.value = null
    }

    fun updateWakeWordSensitivity(sensitivity: Float) {
        viewModelScope.launch {
            prefsRepo.updateWakeWordSensitivity(sensitivity)
        }
    }

    fun resetWakeWordCalibration() {
        viewModelScope.launch {
            prefsRepo.updateWakeWordCalibrationCsv("")
            orchestrator.wakeWordDetector?.applyCalibrationCsv("")
        }
    }

    // ==========================================
    // Persistent Alarms & Reminders Engine
    // ==========================================

    private val _alarmActionStatus = MutableStateFlow<String?>(null)
    val alarmActionStatus: StateFlow<String?> = _alarmActionStatus.asStateFlow()

    fun createAlarmOrReminder(
        title: String,
        kind: String,
        triggerAtMillis: Long,
        repeatDaysCsv: String = ""
    ) {
        viewModelScope.launch {
            val created = alarmReminderRepo.create(
                title = title,
                kind = kind,
                triggerAtMillis = triggerAtMillis,
                repeatDaysCsv = repeatDaysCsv
            )
            val scheduleResult: AlarmScheduleResult = alarmScheduler.schedule(created)
            _alarmActionStatus.value = scheduleResult.message
            privacyAuditRepo.logEvent(
                "ALARM_REMINDER_CREATED",
                "Created ${created.kind} '${created.title}' at ${NaturalTimeParser.formatTimestamp(created.triggerAtMillis)} (exact=${scheduleResult.exactAlarmUsed})."
            )
        }
    }

    fun toggleReminder(item: ScheduledReminderEntity, enabled: Boolean) {
        viewModelScope.launch {
            val updated = alarmReminderRepo.setEnabled(item.id, enabled) ?: return@launch
            if (enabled) {
                val res = alarmScheduler.schedule(updated)
                _alarmActionStatus.value = res.message
            } else {
                alarmScheduler.cancel(updated)
                _alarmActionStatus.value = "Disabled ${updated.kind.lowercase()} \"${updated.title}\"."
            }
        }
    }

    fun snoozeReminder(id: Long, snoozeMinutes: Int = 10) {
        viewModelScope.launch {
            val newTrigger = System.currentTimeMillis() + snoozeMinutes * 60_000L
            val snoozed = alarmReminderRepo.markSnoozed(id, newTrigger) ?: return@launch
            val res = alarmScheduler.schedule(snoozed)
            _alarmActionStatus.value = "Snoozed \"${snoozed.title}\" for $snoozeMinutes minutes. ${res.message}"
        }
    }

    fun deleteReminder(item: ScheduledReminderEntity) {
        viewModelScope.launch {
            alarmScheduler.cancel(item)
            alarmReminderRepo.deleteById(item.id)
            _alarmActionStatus.value = "Deleted ${item.kind.lowercase()} \"${item.title}\"."
        }
    }

    fun clearAlarmActionStatus() {
        _alarmActionStatus.value = null
    }

    fun wipeAllLocalData() {
        viewModelScope.launch {
            chatRepo.clearHistory()
            notifRepo.clearAll()
            noteRepo.clearAll()
            memoryRepo.clearAll()
            callSummaryRepo.clearAll()
            alarmReminderRepo.getAllSnapshot().forEach { alarmScheduler.cancel(it) }
            alarmReminderRepo.clearAll()
            voiceRepo.resetProfile()
            prefsRepo.updateVoiceAuthEnabled(false)
            prefsRepo.updateAiCallAssistantEnabled(false)
            prefsRepo.clearAllCredentials()
            enrollmentPitchSamples.clear()
            enrollmentCentroidSamples.clear()
            enrollmentEnergySamples.clear()
            _enrollmentState.value = EnrollmentState(statusMessage = "Profile reset. Tap to enroll voice.")
            privacyAuditRepo.logEvent("FULL_DATA_WIPE", "User wiped all local chat, notifications, notes, memories, call summaries, alarms/reminders, voice profile, and keys.")
        }
    }
}

