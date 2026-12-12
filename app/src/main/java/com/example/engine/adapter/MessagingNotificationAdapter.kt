package com.example.engine.adapter

import android.content.Context
import com.example.data.repository.NotificationRepository
import com.example.engine.control.PhoneControlEngine
import com.example.engine.control.WhatsAppController
import com.example.engine.control.WhatsAppReplyTone
import com.example.engine.task.AdapterExecutionOutput
import com.example.engine.task.ExecutionAdapter
import com.example.engine.task.TaskExecutionContext
import com.example.engine.task.TaskVerificationStatus
import com.example.engine.task.VerificationOutcome

class MessagingNotificationAdapter(
    private val phoneControl: PhoneControlEngine,
    private val whatsAppController: WhatsAppController,
    private val notificationRepository: NotificationRepository? = null,
    private val androidContext: Context? = null
) : ExecutionAdapter {

    override val adapterName: String = "MessagingNotificationAdapter"

    override suspend fun execute(
        capabilityId: String,
        params: Map<String, String>,
        context: TaskExecutionContext
    ): AdapterExecutionOutput {
        return when (capabilityId) {
            "messaging.send_whatsapp" -> {
                val recipient = params["recipient"].orEmpty().trim()
                val text = (params["message"] ?: params["text"]).orEmpty().trim()
                if (recipient.isBlank() || text.isBlank()) {
                    return AdapterExecutionOutput(
                        dispatched = false,
                        message = "Recipient and message body are required before sending via WhatsApp, Boss."
                    )
                }
                val tone = WhatsAppReplyTone.fromString(params["tone"])
                val notifKey = params["notificationKey"]?.trim()?.takeIf { it.isNotBlank() }
                val draft = whatsAppController.prepareDraft(recipient, text, tone).let {
                    if (notifKey != null) it.copy(notificationKey = notifKey) else it
                }
                val outcome = whatsAppController.dispatchConfirmedMessage(draft)
                AdapterExecutionOutput(
                    dispatched = outcome.dispatched,
                    isManualHandoff = outcome.dispatched && !outcome.usedInlineRemoteInput,
                    message = outcome.summary,
                    outputData = mapOf(
                        "recipient" to draft.recipient,
                        "usedInlineRemoteInput" to outcome.usedInlineRemoteInput.toString()
                    )
                )
            }

            "notifications.reply_active" -> {
                val activeCtx = com.example.engine.control.NotificationAssistantEngine.activeContext.value
                val recipient = (params["recipient"] ?: params["sender"] ?: activeCtx?.sender).orEmpty().trim()
                val text = (params["message"] ?: params["text"]).orEmpty().trim()
                val notifKey = (params["notificationKey"] ?: activeCtx?.notificationKey)?.trim()
                if (recipient.isBlank() || text.isBlank()) {
                    return AdapterExecutionOutput(
                        dispatched = false,
                        message = "Boss, tell me who to reply to and what message to send."
                    )
                }
                val appCtx = androidContext
                    ?: return AdapterExecutionOutput(
                        dispatched = false,
                        message = "Boss, notification reply context is unavailable right now."
                    )
                val result = com.example.engine.control.NotificationAssistantEngine.dispatchRemoteInputReply(
                    context = appCtx,
                    notificationKey = notifKey,
                    senderQuery = recipient,
                    replyText = text
                )
                AdapterExecutionOutput(
                    dispatched = result.sent,
                    isManualHandoff = false,
                    message = result.summary,
                    outputData = mapOf(
                        "recipient" to recipient,
                        "usedInlineRemoteInput" to result.supportsDirectReply.toString(),
                        "verifiedCallback" to result.verifiedByPendingIntentCallback.toString()
                    )
                )
            }

            "messaging.send_sms" -> {
                val recipient = (params["phoneNumber"] ?: params["recipient"] ?: params["contact"]).orEmpty().trim()
                val message = (params["message"] ?: params["text"]).orEmpty().trim()
                if (recipient.isBlank() || message.isBlank()) {
                    return AdapterExecutionOutput(dispatched = false, message = "SMS recipient and message are required.")
                }
                val (ok, msg) = phoneControl.sendSms(recipient, message)
                AdapterExecutionOutput(
                    dispatched = ok,
                    isManualHandoff = ok,
                    message = msg,
                    outputData = mapOf("recipient" to recipient)
                )
            }

            "messaging.open_whatsapp_chat" -> {
                val target = (params["recipient"] ?: params["contact"] ?: "WhatsApp").trim()
                val (ok, msg) = whatsAppController.openChat(target)
                AdapterExecutionOutput(
                    dispatched = ok,
                    isManualHandoff = ok,
                    message = msg
                )
            }

            "notifications.read" -> {
                val repo = notificationRepository
                val speech = if (repo == null) {
                    whatsAppController.getConversationalOverview()
                } else {
                    val recent = repo.getRecentNotifications(5)
                    if (recent.isEmpty()) {
                        "Boss, you have no recent cached notifications right now."
                    } else {
                        val details = recent.joinToString(". ") { "${it.appName} from ${it.senderOrTitle}: ${it.messageContent.take(70)}" }
                        "Boss, here are your latest notifications: $details"
                    }
                }
                AdapterExecutionOutput(
                    dispatched = true,
                    message = speech,
                    alreadyVerifiedStatus = TaskVerificationStatus.VERIFIED_SUCCESS
                )
            }

            "notifications.read_whatsapp_sender" -> {
                val sender = (params["sender"] ?: params["recipient"]).orEmpty().trim()
                if (sender.isBlank()) {
                    val overview = whatsAppController.getConversationalOverview()
                    AdapterExecutionOutput(
                        dispatched = true,
                        message = overview,
                        alreadyVerifiedStatus = TaskVerificationStatus.VERIFIED_SUCCESS
                    )
                } else {
                    val (_, speech) = whatsAppController.readMessagesFromSender(sender)
                    AdapterExecutionOutput(
                        dispatched = true,
                        message = speech,
                        outputData = mapOf("sender" to sender),
                        alreadyVerifiedStatus = TaskVerificationStatus.VERIFIED_SUCCESS
                    )
                }
            }

            "notifications.summarize_whatsapp" -> {
                val summary = whatsAppController.summarizeAllUnread()
                AdapterExecutionOutput(
                    dispatched = true,
                    message = summary,
                    alreadyVerifiedStatus = TaskVerificationStatus.VERIFIED_SUCCESS
                )
            }

            "notifications.next" -> {
                val next = com.example.engine.control.NotificationAssistantEngine.advanceToNextUnread()
                val speech = if (next == null) {
                    "Boss, there are no more unread notifications in the queue."
                } else {
                    "Next message from ${next.sender} on ${next.appName}: ${next.messageText}. Would you like me to reply or read the next one?"
                }
                AdapterExecutionOutput(
                    dispatched = true,
                    message = speech,
                    outputData = mapOf("hasNext" to (next != null).toString()),
                    alreadyVerifiedStatus = TaskVerificationStatus.VERIFIED_SUCCESS
                )
            }

            "notifications.read_full" -> {
                val full = com.example.engine.control.NotificationAssistantEngine.readFullActiveMessage()
                val speech = full ?: "Boss, there is no active message selected to read in full right now."
                AdapterExecutionOutput(
                    dispatched = full != null,
                    message = speech,
                    alreadyVerifiedStatus = if (full != null) TaskVerificationStatus.VERIFIED_SUCCESS else null
                )
            }

            "notifications.stop_reading" -> {
                val remaining = com.example.engine.control.NotificationAssistantEngine.stopReadingAndClearCursor()
                AdapterExecutionOutput(
                    dispatched = true,
                    message = if (remaining > 0) {
                        "Stopped reading notifications, Boss. $remaining unread message${if (remaining == 1) "" else "s"} remain in queue."
                    } else {
                        "Stopped reading notifications, Boss."
                    },
                    alreadyVerifiedStatus = TaskVerificationStatus.VERIFIED_SUCCESS
                )
            }

            else -> AdapterExecutionOutput(
                dispatched = false,
                message = "Unsupported messaging/notification capability: $capabilityId"
            )
        }
    }

    override suspend fun verify(
        capabilityId: String,
        params: Map<String, String>,
        output: AdapterExecutionOutput,
        context: TaskExecutionContext
    ): VerificationOutcome {
        if (!output.dispatched) {
            return VerificationOutcome(
                status = TaskVerificationStatus.VERIFIED_FAILED,
                evidence = output.message
            )
        }

        return when (capabilityId) {
            "messaging.send_whatsapp" -> {
                val inline = output.outputData["usedInlineRemoteInput"] == "true"
                if (inline) {
                    VerificationOutcome(
                        status = TaskVerificationStatus.UNVERIFIED,
                        evidence = "PendingIntent RemoteInput sent to WhatsApp notification; external network delivery is handled by WhatsApp."
                    )
                } else {
                    VerificationOutcome(
                        status = TaskVerificationStatus.LAUNCHED_MANUAL_HANDOFF,
                        evidence = "Opened WhatsApp with prepared draft; tap Send inside WhatsApp to deliver."
                    )
                }
            }

            "messaging.send_sms" -> VerificationOutcome(
                status = TaskVerificationStatus.LAUNCHED_MANUAL_HANDOFF,
                evidence = "Opened Android Messages composer with draft; tap Send inside SMS app."
            )

            "messaging.open_whatsapp_chat" -> VerificationOutcome(
                status = TaskVerificationStatus.LAUNCHED_MANUAL_HANDOFF,
                evidence = "Opened WhatsApp."
            )

            else -> VerificationOutcome(
                status = output.alreadyVerifiedStatus ?: TaskVerificationStatus.VERIFIED_SUCCESS,
                evidence = output.message
            )
        }
    }
}
