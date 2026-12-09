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
    val timestamp: Long = System.currentTimeMillis()
)

