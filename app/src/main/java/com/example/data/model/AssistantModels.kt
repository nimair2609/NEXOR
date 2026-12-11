package com.example.data.model

enum class AssistantVisualState {
    IDLE,
    LISTENING,
    PROCESSING,
    SPEAKING,
    WAITING,
    ERROR
}

data class LatencyMetrics(
    val sttLatencyMs: Long = 0L,
    val aiFirstTokenLatencyMs: Long = 0L,
    val aiTotalLatencyMs: Long = 0L,
    val ttsFirstAudioLatencyMs: Long = 0L,
    val ttsTotalLatencyMs: Long = 0L,
    val endToEndLatencyMs: Long = 0L,
    val lastResponseRoute: String = "READY",
    val cachedTtsHits: Int = 0
)

data class AssistantStatus(
    val visualState: AssistantVisualState = AssistantVisualState.IDLE,
    val currentSpokenText: String = "",
    val streamingText: String = "",
    val lastRecognizedText: String = "",
    val statusMessage: String = "Ready • Say \"Hey NR\" or tap mic",
    val isMicActive: Boolean = false,
    val isWakeWordListening: Boolean = true,
    val isSpeakerVerified: Boolean = true,
    val lastSpeakerConfidence: Float = 1.0f,
    val pendingAction: PendingConfirmationAction? = null,
    val lastInferenceLatencyMs: Long = 0L,
    val latencyMetrics: LatencyMetrics = LatencyMetrics(),
    val currentSessionId: Long = 0L,
    val isTtsSpeaking: Boolean = false,
    val isTtsPaused: Boolean = false,
    val ttsPlaybackState: String = "IDLE", // IDLE, BUFFERING, PLAYING, PAUSED, ERROR
    val activeTtsProvider: String = "ELEVENLABS",
    val lastTtsError: String? = null,
    val audioFocusAcquired: Boolean = false,
    val hardwareEchoCancellationSupported: Boolean = false,
    val hardwareNoiseSuppressionSupported: Boolean = false,
    val lastRecognitionError: String? = null,
    val lastAiError: String? = null,
    val aiConnectionState: String = "READY", // READY, STREAMING, OFFLINE, ERROR
    val lastActionId: String = "NONE",
    val lastActionStatus: String = "IDLE",
    val lastVerificationResult: String = "NONE",
    val proactivePrompt: ProactivePromptItem? = null,
    val mentorMoodHint: String? = null,
    val pendingTaskStep: com.example.engine.task.PendingStepApproval? = null,
    val activeTaskProgress: com.example.engine.task.TaskProgress? = null
)

data class ProactivePromptItem(
    val topicId: String,
    val category: String,
    val message: String,
    val followUpHint: String = "",
    val createdAtMs: Long = System.currentTimeMillis()
)

sealed class PendingConfirmationAction {
    abstract val actionTitle: String
    abstract val targetRecipient: String
    abstract val actionContent: String
    abstract val consequences: String
    abstract val parameters: Map<String, String>

    data class SendWhatsAppMessage(
        val recipientOrGroup: String,
        val message: String,
        val replyTone: String = "FRIENDLY",
        val hasRemoteInput: Boolean = false,
        val notificationKey: String? = null
    ) : PendingConfirmationAction() {
        override val actionTitle: String = "Send WhatsApp Message"
        override val targetRecipient: String = recipientOrGroup
        override val actionContent: String = message
        override val consequences: String = if (hasRemoteInput) {
            "Will dispatch inline reply to $recipientOrGroup via WhatsApp's notification Reply action (final delivery depends on WhatsApp)."
        } else {
            "Will open WhatsApp with your prepared draft for $recipientOrGroup. Tap Send inside WhatsApp to deliver."
        }
        override val parameters: Map<String, String> = mapOf(
            "recipient" to recipientOrGroup,
            "message" to message,
            "tone" to replyTone,
            "delivery_path" to if (hasRemoteInput) "REMOTE_INPUT_INLINE" else "WHATSAPP_INTENT_DRAFT"
        )
    }

    data class SendSms(
        val recipientOrNumber: String,
        val message: String
    ) : PendingConfirmationAction() {
        override val actionTitle: String = "Send SMS"
        override val targetRecipient: String = recipientOrNumber
        override val actionContent: String = message
        override val consequences: String = "Will open your SMS app with a prepared message for $recipientOrNumber. Carrier charges may apply."
        override val parameters: Map<String, String> = mapOf("recipient" to recipientOrNumber, "message" to message)
    }

    data class CallContact(
        val contactName: String,
        val phoneNumber: String?
    ) : PendingConfirmationAction() {
        override val actionTitle: String = "Make Phone Call"
        override val targetRecipient: String = contactName + (if (!phoneNumber.isNullOrBlank()) " ($phoneNumber)" else "")
        override val actionContent: String = "Initiate voice call to $contactName"
        override val consequences: String = "Will place an active cellular phone call to $contactName."
        override val parameters: Map<String, String> = mapOf("contact" to contactName, "phone" to (phoneNumber ?: "default"))
    }

    data class SaveMemory(
        val category: String,
        val title: String,
        val content: String
    ) : PendingConfirmationAction() {
        override val actionTitle: String = "Save Personal Memory"
        override val targetRecipient: String = "Encrypted Local Vault ($category)"
        override val actionContent: String = "$title: $content"
        override val consequences: String = "Will store this personal fact/preference encrypted in on-device memory for future conversations."
        override val parameters: Map<String, String> = mapOf(
            "category" to category,
            "title" to title,
            "content" to content
        )
    }

    data class ClearMemory(
        val category: String? = null
    ) : PendingConfirmationAction() {
        override val actionTitle: String = "Erase Personal Memory"
        override val targetRecipient: String = "Local Secure Storage"
        override val actionContent: String = "Delete ${category ?: "all"} personal memory records"
        override val consequences: String = "Irreversible! Saved memory records will be permanently wiped from on-device database."
        override val parameters: Map<String, String> = mapOf("category" to (category ?: "ALL"))
    }

    data class DeleteNote(
        val noteTitle: String,
        val noteId: Long
    ) : PendingConfirmationAction() {
        override val actionTitle: String = "Delete Note/Task"
        override val targetRecipient: String = "Local Notes"
        override val actionContent: String = "Delete note: \"$noteTitle\""
        override val consequences: String = "Permanently deletes this item from your task and notes planner."
        override val parameters: Map<String, String> = mapOf("title" to noteTitle, "id" to noteId.toString())
    }

    data class TaskPlanStepApproval(
        val stepApproval: com.example.engine.task.PendingStepApproval
    ) : PendingConfirmationAction() {
        override val actionTitle: String = stepApproval.title
        override val targetRecipient: String = stepApproval.targetLabel
        override val actionContent: String = stepApproval.contentPreview
        override val consequences: String = "[${stepApproval.riskLevel.name} RISK] ${stepApproval.consequences}"
        override val parameters: Map<String, String> = stepApproval.frozenParams
    }
}

enum class VoiceAuthStatus {
    VERIFIED,
    REJECTED,
    NOT_ENROLLED,
    DISABLED
}

data class CommandResult(
    val handled: Boolean,
    val speechResponse: String,
    val actionType: String = "CONVERSATION",
    val requiresConfirmation: Boolean = false,
    val pendingAction: PendingConfirmationAction? = null,
    val success: Boolean = true,
    val actionId: String = "ACTION_DEFAULT",
    val parameters: Map<String, String> = emptyMap(),
    val searchResultsJson: String? = null,
    val clarification: com.example.engine.ai.PendingClarification? = null
)

data class PermissionPromptRequest(
    val permissionType: String,
    val title: String,
    val rationale: String,
    val androidPermissions: List<String> = emptyList(),
    val settingsAction: String? = null
)
