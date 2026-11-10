package com.example.data.model

enum class AssistantVisualState {
    IDLE,
    LISTENING,
    PROCESSING,
    SPEAKING,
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
    val lastInferenceLatencyMs: Long = 0L
)

sealed class PendingConfirmationAction {
    data class SendWhatsAppMessage(
        val recipientOrGroup: String,
        val message: String
    ) : PendingConfirmationAction()

    data class SendSms(
        val recipientOrNumber: String,
        val message: String
    ) : PendingConfirmationAction()

    data class CallContact(
        val contactName: String,
        val phoneNumber: String?
    ) : PendingConfirmationAction()

    data class ClearMemory(
        val category: String? = null
    ) : PendingConfirmationAction()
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
