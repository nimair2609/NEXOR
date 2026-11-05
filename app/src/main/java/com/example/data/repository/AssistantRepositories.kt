package com.example.data.repository

import com.example.data.local.dao.ChatDao
import com.example.data.local.dao.NotificationDao
import com.example.data.local.dao.VoiceProfileDao
import com.example.data.local.entity.ChatMessageEntity
import com.example.data.local.entity.NotificationRecordEntity
import com.example.data.local.entity.VoiceProfileEntity
import kotlinx.coroutines.flow.Flow

class ChatRepository(private val chatDao: ChatDao) {
    val recentMessages: Flow<List<ChatMessageEntity>> = chatDao.getRecentMessagesFlow(100)

    suspend fun getRecentMessagesList(limit: Int = 10): List<ChatMessageEntity> =
        chatDao.getRecentMessages(limit)

    suspend fun addMessage(sender: String, message: String, isVoice: Boolean = true, intentAction: String? = null) {
        chatDao.insertMessage(
            ChatMessageEntity(
                sender = sender,
                message = message,
                isVoice = isVoice,
                intentAction = intentAction
            )
        )
    }

    suspend fun clearHistory() {
        chatDao.clearHistory()
    }
}

class NotificationRepository(private val notificationDao: NotificationDao) {
    val allNotifications: Flow<List<NotificationRecordEntity>> =
        notificationDao.getAllNotificationsFlow()

    val whatsAppNotifications: Flow<List<NotificationRecordEntity>> =
        notificationDao.getWhatsAppNotificationsFlow()

    suspend fun getUnreadWhatsAppCount(): Int = notificationDao.getUnreadWhatsAppCount()

    suspend fun getUnreadWhatsAppNotifications(): List<NotificationRecordEntity> =
        notificationDao.getUnreadWhatsAppNotifications()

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
                messageContent = text,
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
