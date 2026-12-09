package com.example

import android.app.Application
import com.example.data.local.NexorDatabase
import com.example.data.repository.BackupManager
import com.example.data.repository.CallSummaryRepository
import com.example.data.repository.ChatRepository
import com.example.data.repository.MemoryRepository
import com.example.data.repository.NexorPreferencesRepository
import com.example.data.repository.NoteRepository
import com.example.data.repository.NotificationRepository
import com.example.data.repository.PrivacyAuditRepository
import com.example.data.repository.VoiceAuthRepository
import com.example.engine.NexorOrchestrator
import com.example.engine.ai.LiteRtLmEngine
import com.example.engine.call.CallAiAssistantController
import com.example.engine.call.CellularAudioFeasibilityEvaluator
import com.example.engine.search.InternetSearchEngine
import com.example.security.NexorCryptoManager
import com.example.telecom.CallManager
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
    val liteRtLmEngine by lazy { LiteRtLmEngine(this) }
    val internetSearchEngine by lazy { InternetSearchEngine() }

    val dialerRoleManager by lazy { DialerRoleManager(this) }
    val cellularAudioFeasibilityEvaluator by lazy { CellularAudioFeasibilityEvaluator(this) }
    val callAiAssistantController by lazy {
        CallAiAssistantController(cellularAudioFeasibilityEvaluator)
    }
    val callManager by lazy {
        CallManager(
            context = this,
            scope = applicationScope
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
            privacyAuditRepository = privacyAuditRepository
        )
    }

    override fun onCreate() {
        super.onCreate()
        orchestrator.initialize()
        applicationScope.launch {
            preferencesRepository.settingsFlow.collect { settings ->
                callAiAssistantController.syncSettings(settings)
            }
        }
    }
}

