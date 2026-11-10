package com.example.data.model

enum class AssistantVisualState {
    IDLE,
    LISTENING,
    PROCESSING,
    SPEAKING,
    WAITING,
    ERROR
}

data class AssistantStatus(
    val visualState: AssistantVisualState = AssistantVisualState.IDLE,
    val currentSpokenText: String = "",
    val lastRecognizedText: String = "",
    val statusMessage: String = "Ready • Say \"Hey NEXOR\" or tap mic",
    val isMicActive: Boolean = false,
    val isWakeWordListening: Boolean = true,
    val isSpeakerVerified: Boolean = true,
    val lastSpeakerConfidence: Float = 1.0f,
    val pendingAction: PendingConfirmationAction? = null,
    val lastInferenceLatencyMs: Long = 0L,
    val currentSessionId: Long = 0L,
    val isTtsSpeaking: Boolean = false,
    val audioFocusAcquired: Boolean = false,
    val hardwareEchoCancellationSupported: Boolean = false,
    val hardwareNoiseSuppressionSupported: Boolean = false,
    val lastRecognitionError: String? = null,
    val lastActionId: String = "NONE",
    val lastActionStatus: String = "IDLE",
    val lastVerificationResult: String = "NONE"
)

sealed class PendingConfirmationAction {
    abstract val actionTitle: String
    abstract val targetRecipient: String
    abstract val actionContent: String
    abstract val consequences: String
    abstract val parameters: Map<String, String>

    data class SendWhatsAppMessage(
        val recipientOrGroup: String,
        val message: String
    ) : PendingConfirmationAction() {
        override val actionTitle: String = "Send WhatsApp Message"
        override val targetRecipient: String = recipientOrGroup
        override val actionContent: String = message
        override val consequences: String = "Will send a live WhatsApp message directly from your phone to $recipientOrGroup."
        override val parameters: Map<String, String> = mapOf("recipient" to recipientOrGroup, "message" to message)
    }

    data class SendSms(
        val recipientOrNumber: String,
        val message: String
    ) : PendingConfirmationAction() {
        override val actionTitle: String = "Send SMS"
        override val targetRecipient: String = recipientOrNumber
        override val actionContent: String = message
        override val consequences: String = "Will transmit an SMS text via carrier network to $recipientOrNumber. Carrier charges may apply."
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
    val parameters: Map<String, String> = emptyMap()
)
