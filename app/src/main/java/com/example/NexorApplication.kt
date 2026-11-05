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
    val chatRepository by lazy { ChatRepository(database.chatDao()) }
    val notificationRepository by lazy { NotificationRepository(database.notificationDao()) }
    val voiceAuthRepository by lazy { VoiceAuthRepository(database.voiceProfileDao()) }

    val orchestrator by lazy {
        NexorOrchestrator(
            context = this,
            scope = applicationScope,
            preferencesRepository = preferencesRepository,
            memoryRepository = memoryRepository,
            chatRepository = chatRepository,
            notificationRepository = notificationRepository,
            voiceAuthRepository = voiceAuthRepository
        )
    }

    override fun onCreate() {
        super.onCreate()
        orchestrator.initialize()
    }
}
