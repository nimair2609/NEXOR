package com.example.ui.viewmodel

import android.app.Application
import android.content.Context
import android.content.Intent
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
import com.example.data.local.entity.ChatMessageEntity
import com.example.data.local.entity.MemoryEntity
import com.example.data.local.entity.NotificationRecordEntity
import com.example.data.local.entity.VoiceProfileEntity
import com.example.data.model.AssistantStatus
import com.example.data.model.AssistantVisualState
import com.example.data.model.PendingConfirmationAction
import com.example.data.repository.NexorSettings
import com.example.engine.voice.SpeakerVerifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class EnrollmentState(
    val step: Int = 0, // 0 = not started, 1..3 = recording sample, 4 = enrolled
    val isRecording: Boolean = false,
    val progress: Float = 0f,
    val samplesCollected: Int = 0,
    val statusMessage: String = "Tap to start voice enrollment"
)

data class DiagnosticsReport(
    val deviceModel: String = "${Build.MANUFACTURER} ${Build.MODEL}",
    val isTargetOppo: Boolean = Build.MODEL.contains("CPH2639", ignoreCase = true) || Build.MANUFACTURER.contains("OPPO", ignoreCase = true),
    val androidVersion: String = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
    val hasMicPermission: Boolean = false,
    val hasNotificationPermission: Boolean = false,
    val hasNotificationListenerAccess: Boolean = false,
    val isBatteryOptimizedIgnored: Boolean = false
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
    private val multiProviderEngine = com.example.engine.ai.MultiProviderAiEngine()

    val assistantStatus: StateFlow<AssistantStatus> = orchestrator.assistantStatus
    val audioWaveRms: StateFlow<Float> = orchestrator.audioWaveRms

    val recentMessages: StateFlow<List<ChatMessageEntity>> = chatRepo.recentMessages
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val personalMemories: StateFlow<List<MemoryEntity>> = memoryRepo.allMemories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allNotes: StateFlow<List<com.example.data.local.entity.NoteEntity>> = noteRepo.allNotes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val whatsAppNotifications: StateFlow<List<NotificationRecordEntity>> = notifRepo.whatsAppNotifications
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val voiceProfile: StateFlow<VoiceProfileEntity?> = voiceRepo.profileFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val settings: StateFlow<NexorSettings> = prefsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), NexorSettings())

    private val _enrollmentState = MutableStateFlow(EnrollmentState())
    val enrollmentState: StateFlow<EnrollmentState> = _enrollmentState.asStateFlow()

    private val _diagnostics = MutableStateFlow(DiagnosticsReport())
    val diagnostics: StateFlow<DiagnosticsReport> = _diagnostics.asStateFlow()

    val connectionTestStatus = MutableStateFlow<String?>(null)
    val isTestingConnection = MutableStateFlow(false)
    val backupRestoreStatus = MutableStateFlow<String?>(null)

    // Temporary enrollment storage
    private val enrollmentPitchSamples = mutableListOf<Float>()
    private val enrollmentCentroidSamples = mutableListOf<Float>()
    private val enrollmentEnergySamples = mutableListOf<Float>()

    init {
        refreshDiagnostics()
    }

    fun onOrbTapped() {
        val current = assistantStatus.value.visualState
        if (current == AssistantVisualState.LISTENING) {
            orchestrator.stopManualListening()
        } else {
            orchestrator.startManualListening()
        }
    }

    fun onEmergencyMuteTapped() {
        viewModelScope.launch {
            val isMuted = settings.value.emergencyMicMute
            prefsRepo.updateEmergencyMicMute(!isMuted)
        }
    }

    fun submitTextCommand(text: String) {
        if (text.isBlank()) return
        // Invoke orchestrator manually
        viewModelScope.launch {
            // Stop speech recognition if listening
            orchestrator.stopManualListening()
            // Submit recognized speech through orchestrator flow
            val method = orchestrator.javaClass.getDeclaredMethod("handleRecognizedSpeech", String::class.java)
            method.isAccessible = true
            method.invoke(orchestrator, text)
        }
    }

    fun confirmPendingAction() {
        submitTextCommand("yes")
    }

    fun cancelPendingAction() {
        submitTextCommand("cancel")
    }

    // Voice Enrollment Workflow
    fun startVoiceEnrollmentSample(stepNumber: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            _enrollmentState.value = _enrollmentState.value.copy(
                step = stepNumber,
                isRecording = true,
                statusMessage = "Listening… Say \"Hey NR, authorize NEXOR assistant\""
            )

            val sampleRate = 16000
            val bufferSize = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            var audioRecord: AudioRecord? = null

            try {
                audioRecord = AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize
                )
                audioRecord.startRecording()

                val buffer = ShortArray(16000 * 2) // 2 seconds sample
                var totalRead = 0
                while (totalRead < buffer.size) {
                    val read = audioRecord.read(buffer, totalRead, buffer.size - totalRead)
                    if (read > 0) totalRead += read
                }

                val features = speakerVerifier.extractFeatures(buffer, sampleRate)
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
                    audioRecord?.stop()
                    audioRecord?.release()
                } catch (e: Exception) {}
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

    // Settings Updates
    fun updateApiKey(key: String) {
        viewModelScope.launch {
            prefsRepo.updateCustomApiKey(key)
        }
    }

    fun updateWakeWordEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.updateWakeWordEnabled(enabled)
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

    fun testAiConnection() {
        val currentSettings = settings.value
        isTestingConnection.value = true
        connectionTestStatus.value = "Testing ${currentSettings.aiProvider} connection…"

        viewModelScope.launch {
            val url = if (currentSettings.aiProvider == "LOCAL_SERVER") currentSettings.localServerUrl else currentSettings.openAiBaseUrl
            val model = if (currentSettings.aiProvider == "LOCAL_SERVER") currentSettings.localServerModel else currentSettings.openAiModel
            val apiKey = currentSettings.customApiKey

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

    // Notes Management
    fun addNote(title: String, content: String, tag: String = "GENERAL") {
        viewModelScope.launch {
            noteRepo.saveNote(title = title, content = content, tag = tag)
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

    // Diagnostics
    fun refreshDiagnostics() {
        val context = app.applicationContext
        val hasMic = ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED
        val hasNotif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
        } else true

        val enabledListeners = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: ""
        val hasNotifListener = enabledListeners.contains(context.packageName)

        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val isIgnoringBattery = powerManager?.isIgnoringBatteryOptimizations(context.packageName) ?: false

        _diagnostics.value = DiagnosticsReport(
            hasMicPermission = hasMic,
            hasNotificationPermission = hasNotif,
            hasNotificationListenerAccess = hasNotifListener,
            isBatteryOptimizedIgnored = isIgnoringBattery
        )
    }
}
