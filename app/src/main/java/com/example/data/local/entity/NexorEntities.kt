package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "personal_memories")
data class MemoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val category: String, // PROFILE, CONTACT, INSTRUCTION, PROJECT, PREFERENCE, PERMANENT, WORKING, KNOWLEDGE
    val title: String,
    val content: String,
    val isProtected: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "personal_notes")
data class NoteEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val title: String,
    val content: String,
    val tag: String = "GENERAL",
    val timestamp: Long = System.currentTimeMillis(),
    val isPinned: Boolean = false
)

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val sender: String, // USER or NEXOR
    val message: String,
    val timestamp: Long = System.currentTimeMillis(),
    val isVoice: Boolean = true,
    val intentAction: String? = null,
    val searchResultsJson: String? = null
)

@Entity(tableName = "notifications_cache")
data class NotificationRecordEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val packageName: String,
    val appName: String,
    val senderOrTitle: String,
    val messageContent: String,
    val postTime: Long = System.currentTimeMillis(),
    val isWhatsApp: Boolean = false,
    val isReadAloud: Boolean = false
)

@Entity(tableName = "voice_profile")
data class VoiceProfileEntity(
    @PrimaryKey
    val profileId: Int = 1, // Single registered owner profile
    val ownerName: String = "Owner",
    val sampleCount: Int = 0,
    val pitchBaselineHz: Float = 0f,
    val spectralCentroidBaseline: Float = 0f,
    val energyVarianceBaseline: Float = 0f,
    val confirmationPhrase: String = "Hey NR authorize",
    val isEnrolled: Boolean = false,
    val pinFallbackHash: String? = null,
    val enrolledTimestamp: Long = 0L
)

@Entity(tableName = "privacy_audit_logs")
data class PrivacyAuditEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val eventType: String, // ENCRYPTION_INIT, DATA_EXPORT, DATA_WIPE, PERMISSION_CHECK, SEARCH_QUERY
    val details: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "call_summaries")
data class CallSummaryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val callId: String,
    val callerLabel: String, // Encrypted via NexorCryptoManager
    val callerNumberMasked: String, // Encrypted via NexorCryptoManager
    val callDirection: String, // INCOMING or OUTGOING
    val durationSeconds: Long = 0L,
    val aiAssisted: Boolean = false,
    val summaryText: String, // Encrypted via NexorCryptoManager
    val notesText: String = "", // Encrypted via NexorCryptoManager
    val timestamp: Long = System.currentTimeMillis(),
    val callTransport: String = "SIM", // SIM, VOIP_SIP, MANUAL
    val reasonForCalling: String = "", // Encrypted via NexorCryptoManager
    val discussionPoints: String = "", // Encrypted via NexorCryptoManager
    val callerRequests: String = "", // Encrypted via NexorCryptoManager
    val datesAndDeadlines: String = "", // Encrypted via NexorCryptoManager
    val commitmentsMade: String = "", // Encrypted via NexorCryptoManager
    val followUpActions: String = "", // Encrypted via NexorCryptoManager
    val urgency: String = "MEDIUM", // LOW, MEDIUM, HIGH, CRITICAL
    val recordingConsentStatus: String = "NOT_ASKED", // GRANTED, DECLINED, NOT_ASKED
    val encryptedTranscript: String = "", // Encrypted via NexorCryptoManager; strictly empty unless GRANTED
    val bossDecision: String = "UNSET", // ANSWER_MYSELF, NEXOR_HANDLE, DECLINED, MANUAL, UNSET
    val linkedCallLogId: String = ""
)

@Entity(tableName = "task_history")
data class TaskHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val planId: String,
    val requestText: String, // Encrypted via NexorCryptoManager
    val detectedLanguage: String = "AUTO",
    val executionState: String,
    val overallSuccess: Boolean = false,
    val summaryMessage: String, // Encrypted via NexorCryptoManager
    val stepCount: Int = 0,
    val createdAtMs: Long = System.currentTimeMillis(),
    val completedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "task_step_audit")
data class TaskStepAuditEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val planId: String,
    val stepId: String,
    val capabilityId: String,
    val title: String,
    val verificationStatus: String,
    val message: String, // Encrypted via NexorCryptoManager
    val evidence: String = "",
    val attempts: Int = 1,
    val durationMs: Long = 0L,
    val timestampMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "scheduled_reminders")
data class ScheduledReminderEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val title: String, // Encrypted via NexorCryptoManager
    val kind: String = "REMINDER", // ALARM or REMINDER
    val triggerAtMillis: Long,
    val repeatDaysCsv: String = "", // "" or e.g. "DAILY", "WEEKDAYS", "1,2,3"
    val isEnabled: Boolean = true,
    val isSnoozed: Boolean = false,
    val isFired: Boolean = false,
    val timezoneId: String = java.util.TimeZone.getDefault().id,
    val requestCode: Int = 0,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "call_scripts")
data class CallScriptEntity(
    @PrimaryKey
    val profileId: String, // PERSONAL or BUSINESS
    val profileDisplayName: String,
    val companyName: String, // Encrypted via NexorCryptoManager
    val language: String = "AUTO",
    val greetingScript: String, // Encrypted
    val introScript: String, // Encrypted
    val callerIdScript: String, // Encrypted
    val purposeScript: String, // Encrypted
    val generalQuestionsScript: String, // Encrypted
    val emergencyScript: String, // Encrypted
    val holdScript: String, // Encrypted
    val transferScript: String, // Encrypted
    val unavailableScript: String, // Encrypted
    val closingScript: String, // Encrypted
    val updatedAtMs: Long = System.currentTimeMillis(),
    val isCustomized: Boolean = false
)
