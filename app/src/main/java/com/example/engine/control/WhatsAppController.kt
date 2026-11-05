package com.example.engine.control

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.example.data.repository.NotificationRepository
import java.net.URLEncoder

data class WhatsAppMessageDraft(
    val recipient: String,
    val text: String,
    val isGroup: Boolean = true
)

class WhatsAppController(
    private val context: Context,
    private val notificationRepository: NotificationRepository
) {
    private val TAG = "WhatsAppController"

    suspend fun getWhatsAppSummary(): String {
        val count = notificationRepository.getUnreadWhatsAppCount()
        val notifications = notificationRepository.getUnreadWhatsAppNotifications()

        if (count == 0 || notifications.isEmpty()) {
            return "You have no new unread WhatsApp notifications at the moment."
        }

        val topNotifications = notifications.take(3)
        val details = topNotifications.joinToString(". ") {
            "From ${it.senderOrTitle}: ${it.messageContent.take(50)}"
        }

        return "You have $count unread WhatsApp notification${if (count > 1) "s" else ""}. $details."
    }

    suspend fun markNotificationsRead() {
        notificationRepository.markWhatsAppRead()
    }

    fun prepareDraft(recipient: String, text: String): WhatsAppMessageDraft {
        val isGroup = recipient.lowercase().contains("group") || recipient.contains("JCS")
        return WhatsAppMessageDraft(
            recipient = recipient.trim(),
            text = text.trim(),
            isGroup = isGroup
        )
    }

    fun openChat(groupOrContactName: String): Pair<Boolean, String> {
        val pm = context.packageManager
        val cleanName = groupOrContactName.trim()

        try {
            // Check if WhatsApp is installed
            val launchIntent = pm.getLaunchIntentForPackage("com.whatsapp")
            if (launchIntent == null) {
                return Pair(false, "WhatsApp is not installed on this device.")
            }

            // Launch WhatsApp
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
            return Pair(true, "Opening WhatsApp for $cleanName.")
        } catch (e: Exception) {
            Log.e(TAG, "Error opening WhatsApp chat", e)
            return Pair(false, "Could not open WhatsApp.")
        }
    }

    fun sendConfirmedMessage(draft: WhatsAppMessageDraft): Pair<Boolean, String> {
        val pm = context.packageManager
        try {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                `package` = "com.whatsapp"
                putExtra(Intent.EXTRA_TEXT, draft.text)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

            if (sendIntent.resolveActivity(pm) != null) {
                context.startActivity(sendIntent)
                return Pair(true, "Opening WhatsApp with your approved message for ${draft.recipient}.")
            } else {
                // Try direct Web link if WhatsApp package isn't directly responding to explicit package intent
                val encodedText = URLEncoder.encode(draft.text, "UTF-8")
                val fallbackIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://api.whatsapp.com/send?text=$encodedText")).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallbackIntent)
                return Pair(true, "Launching WhatsApp message transfer for ${draft.recipient}.")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error sending WhatsApp message", e)
            return Pair(false, "Failed to send message via WhatsApp.")
        }
    }
}
