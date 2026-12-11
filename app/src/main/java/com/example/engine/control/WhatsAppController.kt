package com.example.engine.control

import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.util.Log
import com.example.data.repository.NotificationRepository
import java.net.URLEncoder

data class WhatsAppMessageDraft(
    val recipient: String,
    val text: String,
    val isGroup: Boolean = true,
    val tone: WhatsAppReplyTone = WhatsAppReplyTone.FRIENDLY,
    val hasRemoteInput: Boolean = false,
    val notificationKey: String? = null
)

data class WhatsAppDispatchOutcome(
    val dispatched: Boolean,
    val usedInlineRemoteInput: Boolean,
    val summary: String
)

class WhatsAppController(
    private val context: Context,
    private val notificationRepository: NotificationRepository
) {
    private val TAG = "WhatsAppController"

    suspend fun getGroupedUnreadThreads(): List<WhatsAppSenderGroup> {
        val unread = notificationRepository.getUnreadWhatsAppNotifications()
        if (unread.isEmpty()) return emptyList()

        // Group records cleanly by normalized sender/conversation title
        val groupedByKey = unread.groupBy {
            WhatsAppNotificationCache.normalizeSenderName(it.senderOrTitle).lowercase()
        }

        return groupedByKey.values.map { entries ->
            val sortedNewestFirst = entries.sortedByDescending { it.postTime }
            val displaySender = WhatsAppNotificationCache.normalizeSenderName(sortedNewestFirst.first().senderOrTitle)
            val cachedThread = WhatsAppNotificationCache.findBestThreadForSender(displaySender)

            // Prefer unique chronological messages from MessagingStyle when matching & larger, else DB previews
            val dbMessages = sortedNewestFirst.reversed().map { it.messageContent.trim() }.filter { it.isNotBlank() }.distinct()
            val cachedTexts = cachedThread?.messages?.map { it.text.trim() }?.filter { it.isNotBlank() }.orEmpty()
            val finalMessages = if (cachedTexts.size > dbMessages.size) cachedTexts else dbMessages

            val detectedMedia = cachedThread?.mediaType
                ?: sortedNewestFirst.firstNotNullOfOrNull { WhatsAppNotificationCache.detectMediaTypeFromText(it.messageContent) }

            WhatsAppSenderGroup(
                sender = displaySender,
                messageCount = finalMessages.size.coerceAtLeast(entries.size),
                unreadMessages = finalMessages,
                latestTimestamp = sortedNewestFirst.first().postTime,
                hasMedia = detectedMedia != null || cachedThread?.hasMedia == true,
                mediaType = detectedMedia ?: cachedThread?.mediaType,
                accessibleMediaUri = cachedThread?.accessibleMediaUriString,
                hasInlineBitmap = cachedThread?.hasInlineBitmap == true,
                canInlineReply = cachedThread?.canInlineReply == true,
                notificationKey = cachedThread?.notificationKey
            )
        }.sortedByDescending { it.latestTimestamp }
    }

    suspend fun getConversationalOverview(): String {
        val groups = getGroupedUnreadThreads()
        if (groups.isEmpty()) {
            return "Boss, you don't have any unread WhatsApp notifications right now."
        }

        // Special highlight if only 1 sender and it's a photo notification
        if (groups.size == 1 && groups.first().hasMedia && groups.first().mediaType == "PHOTO") {
            val sender = groups.first().sender
            val captionNote = groups.first().unreadMessages.lastOrNull()
                ?.takeIf { !it.equals("photo", ignoreCase = true) && !it.contains("📷 photo", ignoreCase = true) && it != "[PHOTO]" }
            return if (captionNote != null) {
                "Boss, $sender sent you a photo with the note: \"$captionNote\". Want me to check it or help you reply?"
            } else {
                "Boss, $sender sent you a photo. Want me to check it or open it in WhatsApp?"
            }
        }

        val totalCount = groups.sumOf { it.messageCount }
        val breakdown = groups.take(4).joinToString(" and ") { group ->
            val countWord = numberWord(group.messageCount)
            val suffix = when (group.mediaType) {
                "PHOTO" -> " (including a photo)"
                "VIDEO" -> " (including a video)"
                "AUDIO" -> " (including a voice note)"
                else -> ""
            }
            "${group.sender} sent $countWord message${if (group.messageCount > 1) "s" else ""}$suffix"
        }
        val tail = if (groups.size > 4) " plus ${groups.size - 4} more chats" else ""
        return "Boss, you have ${numberWord(totalCount)} new WhatsApp message${if (totalCount > 1) "s" else ""}. $breakdown$tail. Should I read them?"
    }

    suspend fun readMessagesFromSender(senderQuery: String): Pair<WhatsAppSenderGroup?, String> {
        val groups = getGroupedUnreadThreads()
        if (groups.isEmpty()) {
            return Pair(null, "Boss, I don't see any unread WhatsApp messages at the moment.")
        }

        val cleanQuery = senderQuery.trim().lowercase()
        val matched = groups.firstOrNull { it.sender.lowercase() == cleanQuery }
            ?: groups.firstOrNull { it.sender.lowercase().contains(cleanQuery) || cleanQuery.contains(it.sender.lowercase()) }

        if (matched == null) {
            val available = groups.joinToString(", ") { it.sender }
            return Pair(null, "Boss, I couldn't find unread WhatsApp messages from $senderQuery. Right now you have unread messages from: $available.")
        }

        val speech = buildSenderReadout(matched)
        return Pair(matched, speech)
    }

    suspend fun summarizeAllUnread(): String {
        val groups = getGroupedUnreadThreads()
        if (groups.isEmpty()) {
            return "Boss, your WhatsApp notifications are all caught up — nothing unread right now."
        }
        val lines = groups.take(5).joinToString(" ") { group ->
            buildSenderReadout(group, includeReplyPrompt = false)
        }
        return "$lines Want to reply to anyone, Boss?"
    }

    suspend fun getLatestUnreadContextForSender(senderQuery: String): String {
        val (group, _) = readMessagesFromSender(senderQuery)
        return group?.unreadMessages?.joinToString(". ") ?: ""
    }

    suspend fun getWhatsAppSummary(): String = summarizeAllUnread()

    suspend fun markNotificationsRead() {
        notificationRepository.markWhatsAppRead()
    }

    suspend fun markSenderNotificationsRead(sender: String) {
        notificationRepository.markWhatsAppSenderRead(sender)
    }

    fun prepareDraft(
        recipient: String,
        text: String,
        tone: WhatsAppReplyTone = WhatsAppReplyTone.FRIENDLY
    ): WhatsAppMessageDraft {
        val cachedThread = WhatsAppNotificationCache.findBestThreadForSender(recipient)
        val isGroup = cachedThread?.isGroup
            ?: (recipient.lowercase().contains("group") || recipient.contains("JCS"))
        return WhatsAppMessageDraft(
            recipient = WhatsAppNotificationCache.normalizeSenderName(recipient),
            text = text.trim(),
            isGroup = isGroup,
            tone = tone,
            hasRemoteInput = cachedThread?.canInlineReply == true,
            notificationKey = cachedThread?.notificationKey
        )
    }

    fun openChat(groupOrContactName: String): Pair<Boolean, String> {
        val pm = context.packageManager
        val cleanName = groupOrContactName.trim()

        try {
            val launchIntent = pm.getLaunchIntentForPackage("com.whatsapp")
                ?: pm.getLaunchIntentForPackage("com.whatsapp.w4b")
            if (launchIntent == null) {
                return Pair(false, "WhatsApp is not installed on this device.")
            }

            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
            return Pair(true, "Opening WhatsApp so you can check $cleanName's chat, Boss.")
        } catch (e: Exception) {
            Log.e(TAG, "Error opening WhatsApp chat", e)
            return Pair(false, "Could not open WhatsApp right now.")
        }
    }

    /**
     * Dispatches via Android notification RemoteInput inline reply if a live StatusBarNotification
     * action exists; attaches PendingIntent.OnFinished for OS-level verification.
     * For WhatsApp without an inline handle, opens WhatsApp with the approved draft text.
     * Never claims end-to-end network delivery beyond what Android confirms locally.
     */
    fun sendConfirmedMessage(draft: WhatsAppMessageDraft): Pair<Boolean, String> {
        val outcome = dispatchConfirmedMessage(draft)
        return Pair(outcome.dispatched, outcome.summary)
    }

    fun dispatchConfirmedMessage(draft: WhatsAppMessageDraft): WhatsAppDispatchOutcome {
        val thread = WhatsAppNotificationCache.findByKey(draft.notificationKey)
            ?: WhatsAppNotificationCache.findBestThreadForSender(draft.recipient)
        val remoteAction = thread?.remoteInputAction
        val remoteInputs = remoteAction?.remoteInputs
        val pendingIntent = remoteAction?.actionIntent

        if (remoteInputs != null && remoteInputs.isNotEmpty() && pendingIntent != null) {
            try {
                val fillIntent = Intent()
                val resultsBundle = Bundle()
                remoteInputs.forEach { remoteInput ->
                    resultsBundle.putCharSequence(remoteInput.resultKey, draft.text)
                }
                RemoteInput.addResultsToIntent(remoteInputs, fillIntent, resultsBundle)
                var callbackCode: Int? = null
                val onFinished = android.app.PendingIntent.OnFinished { _, _, resultCode, _, _ ->
                    callbackCode = resultCode
                }
                pendingIntent.send(context, 0, fillIntent, onFinished, null)
                val targetApp = thread.appName.ifBlank { "WhatsApp" }
                val verifyDetail = if (callbackCode != null) {
                    "Android confirmed quick-reply PendingIntent completion (code $callbackCode)."
                } else {
                    "$targetApp handles final background delivery."
                }
                return WhatsAppDispatchOutcome(
                    dispatched = true,
                    usedInlineRemoteInput = true,
                    summary = "Boss, I dispatched your reply to ${draft.recipient} through $targetApp's notification quick-reply action. $verifyDetail"
                )
            } catch (ce: android.app.PendingIntent.CanceledException) {
                Log.w(TAG, "RemoteInput PendingIntent expired/canceled: ${ce.message}")
            } catch (e: Exception) {
                Log.w(TAG, "RemoteInput inline reply dispatch failed: ${e.message}")
            }
        }

        // If the target thread belongs to a non-WhatsApp app that has no RemoteInput reply action,
        // explain the Android limitation honestly instead of hijacking into WhatsApp.
        if (thread != null && thread.packageName != "com.whatsapp" && thread.packageName != "com.whatsapp.w4b") {
            return WhatsAppDispatchOutcome(
                dispatched = false,
                usedInlineRemoteInput = false,
                summary = "Boss, ${thread.appName} does not support direct background replies on this notification from ${thread.sender}."
            )
        }

        val pm = context.packageManager
        try {
            val targetPkg = when {
                pm.getLaunchIntentForPackage("com.whatsapp") != null -> "com.whatsapp"
                pm.getLaunchIntentForPackage("com.whatsapp.w4b") != null -> "com.whatsapp.w4b"
                else -> "com.whatsapp"
            }
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                `package` = targetPkg
                putExtra(Intent.EXTRA_TEXT, draft.text)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

            if (sendIntent.resolveActivity(pm) != null) {
                context.startActivity(sendIntent)
                return WhatsAppDispatchOutcome(
                    dispatched = true,
                    usedInlineRemoteInput = false,
                    summary = "Boss, no active inline quick-reply handle was available, so I opened WhatsApp with your prepared draft for ${draft.recipient}. Just pick the chat and tap Send."
                )
            }

            val encodedText = URLEncoder.encode(draft.text, "UTF-8")
            val fallbackIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://api.whatsapp.com/send?text=$encodedText")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (fallbackIntent.resolveActivity(pm) != null) {
                context.startActivity(fallbackIntent)
                return WhatsAppDispatchOutcome(
                    dispatched = true,
                    usedInlineRemoteInput = false,
                    summary = "Opened WhatsApp message transfer with your draft for ${draft.recipient}. Tap Send in WhatsApp to finish."
                )
            }
            return WhatsAppDispatchOutcome(
                dispatched = false,
                usedInlineRemoteInput = false,
                summary = "WhatsApp isn't available on this device, so I kept your draft ready here, Boss."
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error sending WhatsApp message", e)
            return WhatsAppDispatchOutcome(
                dispatched = false,
                usedInlineRemoteInput = false,
                summary = "Couldn't hand off the draft to WhatsApp (${e.message ?: "unknown error"})."
            )
        }
    }

    /**
     * Loads a legitimate user-selected or notification-exposed image without claiming access
     * when Android blocks the URI or only text exists.
     */
    fun loadAccessibleBitmap(uriString: String?, notificationKey: String? = null): Bitmap? {
        WhatsAppNotificationCache.getInlineBitmap(notificationKey)?.let { return it }
        if (uriString.isNullOrBlank()) return null

        return try {
            val uri = Uri.parse(uriString)
            val firstByte = context.contentResolver.openInputStream(uri)?.use { it.read() } ?: -1
            if (firstByte == -1) {
                return null
            }
            val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, boundsOptions)
            }
            if (boundsOptions.outWidth <= 0 || boundsOptions.outHeight <= 0) {
                return null
            }
            val maxDim = maxOf(boundsOptions.outWidth, boundsOptions.outHeight)
            val sampleSize = if (maxDim > 1024) (maxDim / 1024).coerceAtLeast(1) else 1
            val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, decodeOptions)
            }
        } catch (se: SecurityException) {
            Log.w(TAG, "No permission to read URI directly: ${se.message}")
            null
        } catch (e: Exception) {
            Log.w(TAG, "Could not decode image URI: ${e.message}")
            null
        }
    }

    private fun buildSenderReadout(group: WhatsAppSenderGroup, includeReplyPrompt: Boolean = true): String {
        val textPreviews = group.unreadMessages
            .filter {
                !it.equals("photo", ignoreCase = true) &&
                    !it.equals("[PHOTO]", ignoreCase = true) &&
                    !it.contains("📷 photo", ignoreCase = true)
            }

        val body = when {
            group.hasMedia && group.mediaType == "PHOTO" && textPreviews.isEmpty() -> {
                if (group.hasInlineBitmap || !group.accessibleMediaUri.isNullOrBlank()) {
                    "${group.sender} sent you a photo preview — I can check what's in it if you want."
                } else {
                    "${group.sender} sent you a photo (Android only passed the photo notification, not the image file itself, so I haven't viewed the picture). Want to open it in WhatsApp or pick it for me to check?"
                }
            }
            textPreviews.size == 1 -> {
                val mediaNote = if (group.hasMedia && group.mediaType != null) " (along with a ${group.mediaType.lowercase()})" else ""
                "${group.sender} said: \"${textPreviews.first()}\"$mediaNote."
            }
            textPreviews.size > 1 -> {
                val combined = textPreviews.take(4).joinToString(" — then ") { "\"$it\"" }
                val extra = if (textPreviews.size > 4) " (plus ${textPreviews.size - 4} more messages)" else ""
                "${group.sender} sent ${group.messageCount} messages: $combined$extra."
            }
            else -> "${group.sender} sent a ${group.mediaType?.lowercase() ?: "media"} notification."
        }

        return if (includeReplyPrompt) "$body Want to reply, Boss?" else body
    }

    private fun numberWord(n: Int): String = when (n) {
        1 -> "one"
        2 -> "two"
        3 -> "three"
        4 -> "four"
        5 -> "five"
        else -> n.toString()
    }
}
