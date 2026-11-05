package com.example

import android.app.Application
import com.example.data.local.NexorDatabase
import com.example.data.repository.ChatRepository
import com.example.data.repository.MemoryRepository
import com.example.data.repository.NexorPreferencesRepository
import com.example.data.repository.NotificationRepository
import com.example.data.repository.VoiceAuthRepository
import com.example.engine.NexorOrchestrator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class NexorApplication : Application() {

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    val database by lazy { NexorDatabase.getDatabase(this) }
    val preferencesRepository by lazy { NexorPreferencesRepository(this) }
    val memoryRepository by lazy { MemoryRepository(database.memoryDao()) }
    val noteRepository by lazy { com.example.data.repository.NoteRepository(database.noteDao()) }
    val backupManager by lazy { com.example.data.repository.BackupManager(memoryRepository, noteRepository) }
    val chatRepository by lazy { ChatRepository(database.chatDao()) }
    val notificationRepository by lazy { NotificationRepository(database.notificationDao()) }
    val voiceAuthRepository by lazy { VoiceAuthRepository(database.voiceProfileDao()) }
    val liteRtLmEngine by lazy { com.example.engine.ai.LiteRtLmEngine(this) }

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
            liteRtLmEngine = liteRtLmEngine
        )
    }

    override fun onCreate() {
        super.onCreate()
        orchestrator.initialize()
    }
}
