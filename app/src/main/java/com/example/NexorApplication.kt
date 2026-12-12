package com.example

import android.app.Application
import com.example.alarm.NexorAlarmScheduler
import com.example.data.local.NexorDatabase
import com.example.data.repository.AlarmReminderRepository
import com.example.data.repository.BackupManager
import com.example.data.repository.CallScriptRepository
import com.example.data.repository.CallSummaryRepository
import com.example.data.repository.ChatRepository
import com.example.data.repository.MemoryRepository
import com.example.data.repository.NexorPreferencesRepository
import com.example.data.repository.NoteRepository
import com.example.data.repository.NotificationRepository
import com.example.data.repository.PrivacyAuditRepository
import com.example.data.repository.VoiceAuthRepository
import com.example.engine.NexorOrchestrator
import com.example.engine.PriorityInterruptionEngine
import com.example.engine.ai.LiteRtLmEngine
import com.example.engine.call.CallAiAssistantController
import com.example.engine.call.CallReceptionistController
import com.example.engine.call.CellularAudioFeasibilityEvaluator
import com.example.engine.call.VoipReceptionistAudioBridge
import com.example.engine.search.InternetSearchEngine
import com.example.engine.task.TaskHistoryRepository
import com.example.media.MusicPlayerController
import com.example.media.YouTubeIframeController
import com.example.security.NexorCryptoManager
import com.example.security.ScreenControlManager
import com.example.telecom.CallManager
import com.example.telecom.CallNotificationManager
import com.example.telecom.DialerRoleManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class NexorApplication : Application() {

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    val cryptoManager by lazy { NexorCryptoManager() }
    val database by lazy { NexorDatabase.getDatabase(this) }
    val preferencesRepository by lazy { NexorPreferencesRepository(this, cryptoManager) }
    val memoryRepository by lazy { MemoryRepository(database.memoryDao(), cryptoManager) }
    val noteRepository by lazy { NoteRepository(database.noteDao(), cryptoManager) }
    val backupManager by lazy { BackupManager(memoryRepository, noteRepository) }
    val chatRepository by lazy { ChatRepository(database.chatDao(), cryptoManager) }
    val notificationRepository by lazy { NotificationRepository(database.notificationDao(), cryptoManager) }
    val voiceAuthRepository by lazy { VoiceAuthRepository(database.voiceProfileDao()) }
    val privacyAuditRepository by lazy { PrivacyAuditRepository(database.privacyAuditDao()) }
    val callSummaryRepository by lazy { CallSummaryRepository(database.callSummaryDao(), cryptoManager) }
    val taskHistoryRepository by lazy { TaskHistoryRepository(database.taskHistoryDao(), cryptoManager) }
    val alarmReminderRepository by lazy { AlarmReminderRepository(database.scheduledReminderDao(), cryptoManager) }
    val nexorAlarmScheduler by lazy { NexorAlarmScheduler(this) }
    val priorityInterruptionEngine by lazy { PriorityInterruptionEngine() }
    val screenControlManager by lazy { ScreenControlManager(this) }
    val callScriptRepository by lazy { CallScriptRepository(database.callScriptDao(), cryptoManager) }
    val musicPlayerController by lazy { MusicPlayerController(this, applicationScope) }
    val youTubeIframeController by lazy { YouTubeIframeController(this) }
    val liteRtLmEngine by lazy { LiteRtLmEngine(this) }
    val internetSearchEngine by lazy { InternetSearchEngine() }

    val dialerRoleManager by lazy { DialerRoleManager(this) }
    val cellularAudioFeasibilityEvaluator by lazy { CellularAudioFeasibilityEvaluator(this) }
    val voipReceptionistAudioBridge by lazy { VoipReceptionistAudioBridge(this) }
    val callNotificationManager by lazy { CallNotificationManager(this) }
    val callAiAssistantController by lazy {
        CallAiAssistantController(cellularAudioFeasibilityEvaluator)
    }
    val callManager: CallManager by lazy {
        CallManager(
            context = this,
            scope = applicationScope,
            onAllCallsEndedCallback = { endedRecord ->
                callReceptionistController.endCallAndPrepareBossReport(endedRecord)
            }
        )
    }

    val orchestrator by lazy {
        NexorOrchestrator(
            context = this,
            scope = applicationScope,
            preferencesRepository = preferencesRepository,
            memoryRepository = memoryRepository,
            noteRepository = noteRepository,
            chatRepository = chatRepository,
            notificationRepository = notificationRepository,
            voiceAuthRepository = voiceAuthRepository,
            liteRtLmEngine = liteRtLmEngine,
            internetSearchEngine = internetSearchEngine,
            privacyAuditRepository = privacyAuditRepository,
            taskHistoryRepository = taskHistoryRepository,
            callManager = callManager,
            musicPlayerController = musicPlayerController,
            alarmReminderRepository = alarmReminderRepository,
            nexorAlarmScheduler = nexorAlarmScheduler,
            youTubeIframeController = youTubeIframeController,
            screenControlManager = screenControlManager,
            priorityInterruptionEngine = priorityInterruptionEngine
        )
    }

    val callReceptionistController: CallReceptionistController by lazy {
        CallReceptionistController(
            context = this,
            scope = applicationScope,
            callManager = callManager,
            feasibilityEvaluator = cellularAudioFeasibilityEvaluator,
            voipBridge = voipReceptionistAudioBridge,
            callSummaryRepository = callSummaryRepository,
            callAiController = callAiAssistantController,
            multiProviderAiEngine = orchestrator.multiProviderAiEngine,
            privacyAuditRepository = privacyAuditRepository,
            callNotificationManager = callNotificationManager,
            ttsProvider = { orchestrator.ttsManager },
            voiceListenCallback = { onResult -> orchestrator.listenOnceForReceptionist(onResult) },
            callScriptRepository = callScriptRepository,
            priorityEngine = priorityInterruptionEngine
        )
    }

    override fun onCreate() {
        super.onCreate()
        orchestrator.initialize()
        applicationScope.launch(Dispatchers.IO) {
            callScriptRepository.ensureDefaultsSeeded()
        }
        applicationScope.launch {
            preferencesRepository.settingsFlow.collect { settings ->
                callAiAssistantController.syncSettings(settings)
                callReceptionistController.syncSettings(settings)
            }
        }
    }
}

