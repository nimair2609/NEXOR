package com.example.data.repository

import com.example.data.local.dao.CallSummaryDao
import com.example.data.local.dao.ChatDao
import com.example.data.local.dao.NotificationDao
import com.example.data.local.dao.PrivacyAuditDao
import com.example.data.local.dao.ScheduledReminderDao
import com.example.data.local.dao.VoiceProfileDao
import com.example.data.local.entity.CallSummaryEntity
import com.example.data.local.entity.ChatMessageEntity
import com.example.data.local.entity.NotificationRecordEntity
import com.example.data.local.entity.PrivacyAuditEntity
import com.example.data.local.entity.ScheduledReminderEntity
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

    suspend fun markWhatsAppSenderRead(senderQuery: String) {
        if (senderQuery.isNotBlank()) {
            notificationDao.markWhatsAppSenderRead(senderQuery.trim())
        }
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

class CallSummaryRepository(
    private val callSummaryDao: CallSummaryDao,
    private val cryptoManager: NexorCryptoManager = NexorCryptoManager()
) {
    private fun CallSummaryEntity.decrypted(): CallSummaryEntity = copy(
        callerLabel = cryptoManager.decrypt(callerLabel),
        callerNumberMasked = cryptoManager.decrypt(callerNumberMasked),
        summaryText = cryptoManager.decrypt(summaryText),
        notesText = cryptoManager.decrypt(notesText),
        reasonForCalling = if (reasonForCalling.isBlank()) "" else cryptoManager.decrypt(reasonForCalling),
        discussionPoints = if (discussionPoints.isBlank()) "" else cryptoManager.decrypt(discussionPoints),
        callerRequests = if (callerRequests.isBlank()) "" else cryptoManager.decrypt(callerRequests),
        datesAndDeadlines = if (datesAndDeadlines.isBlank()) "" else cryptoManager.decrypt(datesAndDeadlines),
        commitmentsMade = if (commitmentsMade.isBlank()) "" else cryptoManager.decrypt(commitmentsMade),
        followUpActions = if (followUpActions.isBlank()) "" else cryptoManager.decrypt(followUpActions),
        encryptedTranscript = if (encryptedTranscript.isBlank()) "" else cryptoManager.decrypt(encryptedTranscript)
    )

    val allSummaries: Flow<List<CallSummaryEntity>> = callSummaryDao.getAllSummariesFlow().map { list ->
        list.map { it.decrypted() }
    }

    suspend fun getAllSummariesSnapshot(): List<CallSummaryEntity> =
        callSummaryDao.getAllSummaries().map { it.decrypted() }

    suspend fun getSummaryById(id: Long): CallSummaryEntity? =
        callSummaryDao.getSummaryById(id)?.decrypted()

    suspend fun saveCallSummary(
        callId: String,
        callerLabel: String,
        rawPhoneNumber: String,
        callDirection: String,
        durationSeconds: Long,
        aiAssisted: Boolean,
        summaryText: String,
        notesText: String = "",
        bossDecision: String = if (aiAssisted) "NEXOR_HANDLE" else "MANUAL"
    ): Long {
        val maskedNumber = maskPhoneNumber(rawPhoneNumber)
        return callSummaryDao.insertSummary(
            CallSummaryEntity(
                callId = callId,
                callerLabel = cryptoManager.encrypt(callerLabel.ifBlank { "Unknown Caller" }),
                callerNumberMasked = cryptoManager.encrypt(maskedNumber),
                callDirection = callDirection,
                durationSeconds = durationSeconds.coerceAtLeast(0L),
                aiAssisted = aiAssisted,
                summaryText = cryptoManager.encrypt(summaryText.trim()),
                notesText = cryptoManager.encrypt(notesText.trim()),
                callTransport = "MANUAL",
                bossDecision = bossDecision,
                linkedCallLogId = callId
            )
        )
    }

    suspend fun saveStructuredReceptionistNote(
        callId: String,
        callTransport: String,
        callerLabel: String,
        rawPhoneNumber: String,
        callDirection: String,
        durationSeconds: Long,
        aiAssisted: Boolean,
        reasonForCalling: String,
        summaryText: String,
        discussionPoints: String,
        callerRequests: String,
        datesAndDeadlines: String,
        commitmentsMade: String,
        followUpActions: String,
        urgency: String,
        recordingConsentStatus: String,
        transcriptText: String,
        bossDecision: String,
        notesText: String = "",
        timestampMs: Long = System.currentTimeMillis()
    ): Long {
        val maskedNumber = maskPhoneNumber(rawPhoneNumber)
        val normalizedConsent = recordingConsentStatus.uppercase().let {
            if (it in setOf("GRANTED", "DECLINED", "NOT_ASKED")) it else "NOT_ASKED"
        }
        // Strict consent enforcement: NEVER persist transcript if consent != GRANTED
        val safeTranscript = if (normalizedConsent == "GRANTED" && transcriptText.isNotBlank()) {
            cryptoManager.encrypt(transcriptText.trim())
        } else {
            ""
        }
        val normalizedUrgency = urgency.uppercase().let {
            if (it in setOf("LOW", "MEDIUM", "HIGH", "CRITICAL")) it else "MEDIUM"
        }
        return callSummaryDao.insertSummary(
            CallSummaryEntity(
                callId = callId,
                callerLabel = cryptoManager.encrypt(callerLabel.ifBlank { "Unknown Caller" }),
                callerNumberMasked = cryptoManager.encrypt(maskedNumber),
                callDirection = callDirection,
                durationSeconds = durationSeconds.coerceAtLeast(0L),
                aiAssisted = aiAssisted,
                summaryText = cryptoManager.encrypt(summaryText.trim()),
                notesText = if (notesText.isBlank()) "" else cryptoManager.encrypt(notesText.trim()),
                timestamp = timestampMs,
                callTransport = callTransport,
                reasonForCalling = if (reasonForCalling.isBlank()) "" else cryptoManager.encrypt(reasonForCalling.trim()),
                discussionPoints = if (discussionPoints.isBlank()) "" else cryptoManager.encrypt(discussionPoints.trim()),
                callerRequests = if (callerRequests.isBlank()) "" else cryptoManager.encrypt(callerRequests.trim()),
                datesAndDeadlines = if (datesAndDeadlines.isBlank()) "" else cryptoManager.decryptOrEncryptClean(cryptoManager, datesAndDeadlines),
                commitmentsMade = if (commitmentsMade.isBlank()) "" else cryptoManager.encrypt(commitmentsMade.trim()),
                followUpActions = if (followUpActions.isBlank()) "" else cryptoManager.encrypt(followUpActions.trim()),
                urgency = normalizedUrgency,
                recordingConsentStatus = normalizedConsent,
                encryptedTranscript = safeTranscript,
                bossDecision = bossDecision,
                linkedCallLogId = callId
            )
        )
    }

    suspend fun updateCallSummaryNote(
        id: Long,
        callerLabel: String,
        reasonForCalling: String,
        summaryText: String,
        followUpActions: String,
        datesAndDeadlines: String,
        urgency: String,
        notesText: String
    ): Boolean {
        val existingRaw = callSummaryDao.getSummaryById(id) ?: return false
        val normalizedUrgency = urgency.uppercase().let {
            if (it in setOf("LOW", "MEDIUM", "HIGH", "CRITICAL")) it else existingRaw.urgency
        }
        callSummaryDao.updateSummary(
            existingRaw.copy(
                callerLabel = cryptoManager.encrypt(callerLabel.ifBlank { "Unknown Caller" }),
                reasonForCalling = if (reasonForCalling.isBlank()) "" else cryptoManager.encrypt(reasonForCalling.trim()),
                summaryText = cryptoManager.encrypt(summaryText.trim()),
                followUpActions = if (followUpActions.isBlank()) "" else cryptoManager.encrypt(followUpActions.trim()),
                datesAndDeadlines = if (datesAndDeadlines.isBlank()) "" else cryptoManager.encrypt(datesAndDeadlines.trim()),
                urgency = normalizedUrgency,
                notesText = if (notesText.isBlank()) "" else cryptoManager.encrypt(notesText.trim())
            )
        )
        return true
    }

    suspend fun wipeTranscriptForRecord(id: Long): Boolean {
        val existingRaw = callSummaryDao.getSummaryById(id) ?: return false
        callSummaryDao.updateSummary(
            existingRaw.copy(
                recordingConsentStatus = "DECLINED",
                encryptedTranscript = ""
            )
        )
        return true
    }

    suspend fun deleteSummary(id: Long) {
        callSummaryDao.deleteSummaryById(id)
    }

    suspend fun clearAll() {
        callSummaryDao.clearAllSummaries()
    }

    companion object {
        fun maskPhoneNumber(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.length <= 4) return trimmed
            val tail = trimmed.takeLast(4)
            return "${"*".repeat((trimmed.length - 4).coerceAtMost(8))}$tail"
        }
    }
}

private fun NexorCryptoManager.decryptOrEncryptClean(crypto: NexorCryptoManager, plain: String): String =
    crypto.encrypt(plain.trim())

class AlarmReminderRepository(
    private val dao: ScheduledReminderDao,
    private val cryptoManager: NexorCryptoManager = NexorCryptoManager()
) {
    private fun ScheduledReminderEntity.decrypted(): ScheduledReminderEntity =
        copy(title = cryptoManager.decrypt(title))

    val allRemindersFlow: Flow<List<ScheduledReminderEntity>> = dao.getAllFlow().map { list ->
        list.map { it.decrypted() }
    }

    suspend fun getAllSnapshot(): List<ScheduledReminderEntity> =
        dao.getAllSnapshot().map { it.decrypted() }

    suspend fun getEnabledUpcoming(minTimeMs: Long = System.currentTimeMillis() - 60_000L): List<ScheduledReminderEntity> =
        dao.getEnabledUpcoming(minTimeMs).map { it.decrypted() }

    suspend fun getById(id: Long): ScheduledReminderEntity? =
        dao.getById(id)?.decrypted()

    suspend fun create(
        title: String,
        kind: String,
        triggerAtMillis: Long,
        repeatDaysCsv: String = ""
    ): ScheduledReminderEntity {
        val cleanTitle = title.trim().ifBlank {
            if (kind == "ALARM") "NEXOR Alarm" else "NEXOR Reminder"
        }
        val requestCode = ((System.currentTimeMillis() % Int.MAX_VALUE).toInt()).coerceAtLeast(10_000)
        val rawEntity = ScheduledReminderEntity(
            title = cryptoManager.encrypt(cleanTitle),
            kind = if (kind.uppercase() == "ALARM") "ALARM" else "REMINDER",
            triggerAtMillis = triggerAtMillis,
            repeatDaysCsv = repeatDaysCsv.trim(),
            isEnabled = true,
            isSnoozed = false,
            isFired = false,
            timezoneId = java.util.TimeZone.getDefault().id,
            requestCode = requestCode
        )
        val insertedId = dao.insert(rawEntity)
        val finalReqCode = (insertedId.toInt() + 30_000).coerceAtLeast(10_000)
        val updatedRaw = rawEntity.copy(id = insertedId, requestCode = finalReqCode)
        dao.update(updatedRaw)
        return updatedRaw.copy(title = cleanTitle)
    }

    suspend fun setEnabled(id: Long, enabled: Boolean): ScheduledReminderEntity? {
        val existingRaw = dao.getById(id) ?: return null
        val updated = existingRaw.copy(
            isEnabled = enabled,
            isFired = if (enabled) false else existingRaw.isFired,
            isSnoozed = if (!enabled) false else existingRaw.isSnoozed
        )
        dao.update(updated)
        return updated.decrypted()
    }

    suspend fun markSnoozed(id: Long, newTriggerAtMillis: Long): ScheduledReminderEntity? {
        val existingRaw = dao.getById(id) ?: return null
        val updated = existingRaw.copy(
            triggerAtMillis = newTriggerAtMillis,
            isEnabled = true,
            isSnoozed = true,
            isFired = false
        )
        dao.update(updated)
        return updated.decrypted()
    }

    suspend fun markFired(id: Long, nextRepeatTriggerAtMillis: Long? = null): ScheduledReminderEntity? {
        val existingRaw = dao.getById(id) ?: return null
        val updated = if (nextRepeatTriggerAtMillis != null && existingRaw.repeatDaysCsv.isNotBlank()) {
            existingRaw.copy(
                triggerAtMillis = nextRepeatTriggerAtMillis,
                isEnabled = true,
                isSnoozed = false,
                isFired = false
            )
        } else {
            existingRaw.copy(
                isEnabled = false,
                isSnoozed = false,
                isFired = true
            )
        }
        dao.update(updated)
        return updated.decrypted()
    }

    suspend fun deleteById(id: Long) {
        dao.deleteById(id)
    }

    suspend fun clearAll() {
        dao.clearAll()
    }
}
