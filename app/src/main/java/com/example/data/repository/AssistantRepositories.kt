package com.example.data.repository

import com.example.data.local.dao.ChatDao
import com.example.data.local.dao.NotificationDao
import com.example.data.local.dao.PrivacyAuditDao
import com.example.data.local.dao.VoiceProfileDao
import com.example.data.local.entity.ChatMessageEntity
import com.example.data.local.entity.NotificationRecordEntity
import com.example.data.local.entity.PrivacyAuditEntity
import com.example.data.local.entity.VoiceProfileEntity
import com.example.security.NexorCryptoManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class ChatRepository(
    private val chatDao: ChatDao,
    private val cryptoManager: NexorCryptoManager = NexorCryptoManager()
) {
    private fun ChatMessageEntity.decrypted(): ChatMessageEntity =
        copy(
            message = cryptoManager.decrypt(message),
            searchResultsJson = searchResultsJson?.let { cryptoManager.decrypt(it) }
        )

    val recentMessages: Flow<List<ChatMessageEntity>> = chatDao.getRecentMessagesFlow(100).map { list ->
        list.map { it.decrypted() }
    }

    suspend fun getRecentMessagesList(limit: Int = 10): List<ChatMessageEntity> =
        chatDao.getRecentMessages(limit).map { it.decrypted() }

    suspend fun addMessage(
        sender: String,
        message: String,
        isVoice: Boolean = true,
        intentAction: String? = null,
        searchResultsJson: String? = null
    ) {
        chatDao.insertMessage(
            ChatMessageEntity(
                sender = sender,
                message = cryptoManager.encrypt(message),
                isVoice = isVoice,
                intentAction = intentAction,
                searchResultsJson = searchResultsJson?.takeIf { it.isNotBlank() }?.let { cryptoManager.encrypt(it) }
            )
        )
    }

    suspend fun clearHistory() {
        chatDao.clearHistory()
    }
}

class NotificationRepository(
    private val notificationDao: NotificationDao,
    private val cryptoManager: NexorCryptoManager = NexorCryptoManager()
) {
    private fun NotificationRecordEntity.decrypted(): NotificationRecordEntity =
        copy(messageContent = cryptoManager.decrypt(messageContent))

    val allNotifications: Flow<List<NotificationRecordEntity>> =
        notificationDao.getAllNotificationsFlow().map { list -> list.map { it.decrypted() } }

    val whatsAppNotifications: Flow<List<NotificationRecordEntity>> =
        notificationDao.getWhatsAppNotificationsFlow().map { list -> list.map { it.decrypted() } }

    suspend fun getRecentNotifications(limit: Int = 10): List<NotificationRecordEntity> =
        notificationDao.getRecentNotifications(limit).map { it.decrypted() }

    suspend fun getUnreadWhatsAppCount(): Int = notificationDao.getUnreadWhatsAppCount()

    suspend fun getUnreadWhatsAppNotifications(): List<NotificationRecordEntity> =
        notificationDao.getUnreadWhatsAppNotifications().map { it.decrypted() }

    suspend fun recordNotification(
        packageName: String,
        appName: String,
        title: String,
        text: String,
        isWhatsApp: Boolean
    ) {
        notificationDao.insertNotification(
            NotificationRecordEntity(
                packageName = packageName,
                appName = appName,
                senderOrTitle = title,
                messageContent = cryptoManager.encrypt(text),
                isWhatsApp = isWhatsApp,
                isReadAloud = false
            )
        )
    }

    suspend fun markWhatsAppRead() {
        notificationDao.markWhatsAppRead()
    }

    suspend fun clearAll() {
        notificationDao.clearAllNotifications()
    }
}

class VoiceAuthRepository(private val voiceProfileDao: VoiceProfileDao) {
    val profileFlow: Flow<VoiceProfileEntity?> = voiceProfileDao.getProfileFlow()

    suspend fun getProfile(): VoiceProfileEntity? = voiceProfileDao.getProfile()

    suspend fun saveProfile(
        ownerName: String,
        sampleCount: Int,
        pitchHz: Float,
        spectralCentroid: Float,
        energyVariance: Float,
        confirmationPhrase: String
    ) {
        val entity = VoiceProfileEntity(
            profileId = 1,
            ownerName = ownerName,
            sampleCount = sampleCount,
            pitchBaselineHz = pitchHz,
            spectralCentroidBaseline = spectralCentroid,
            energyVarianceBaseline = energyVariance,
            confirmationPhrase = confirmationPhrase,
            isEnrolled = true,
            enrolledTimestamp = System.currentTimeMillis()
        )
        voiceProfileDao.saveProfile(entity)
    }

    suspend fun resetProfile() {
        voiceProfileDao.deleteProfile()
    }
}

class PrivacyAuditRepository(private val privacyAuditDao: PrivacyAuditDao) {
    val auditLogs: Flow<List<PrivacyAuditEntity>> = privacyAuditDao.getAuditLogsFlow()

    suspend fun logEvent(eventType: String, details: String) {
        privacyAuditDao.insertAuditLog(
            PrivacyAuditEntity(
                eventType = eventType,
                details = details
            )
        )
    }

    suspend fun clearLogs() {
        privacyAuditDao.clearAuditLogs()
    }
}
