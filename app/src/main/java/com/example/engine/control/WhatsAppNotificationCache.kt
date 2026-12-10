package com.example.engine.control

import android.app.Notification
import android.graphics.Bitmap
import java.util.concurrent.ConcurrentHashMap

data class CachedWhatsAppMsg(
    val sender: String,
    val text: String,
    val timestamp: Long,
    val mediaType: String? = null,
    val mediaUriString: String? = null,
    val hasInlineBitmap: Boolean = false
)

data class CachedWhatsAppThread(
    val notificationKey: String,
    val sender: String,
    val conversationTitle: String,
    val isGroup: Boolean,
    val messages: List<CachedWhatsAppMsg>,
    val remoteInputAction: Notification.Action? = null,
    val hasMedia: Boolean = false,
    val mediaType: String? = null,
    val accessibleMediaUriString: String? = null,
    val hasInlineBitmap: Boolean = false,
    val latestTimestamp: Long = System.currentTimeMillis()
) {
    val canInlineReply: Boolean
        get() = remoteInputAction?.remoteInputs?.isNotEmpty() == true && remoteInputAction.actionIntent != null
}

/**
 * In-memory runtime cache of active WhatsApp StatusBarNotification capabilities:
 * MessagingStyle messages, RemoteInput inline reply actions, and media URI/Bitmap availability.
 * Android does not persist PendingIntents across process death; this cache mirrors live SBNs cleanly.
 */
object WhatsAppNotificationCache {

    private const val MAX_CACHED_THREADS = 60
    private val threadsByKey = ConcurrentHashMap<String, CachedWhatsAppThread>()
    private val inlineBitmapsByKey = ConcurrentHashMap<String, Bitmap>()

    fun putThread(thread: CachedWhatsAppThread, inlineBitmap: Bitmap? = null) {
        if (threadsByKey.size >= MAX_CACHED_THREADS) {
            val oldestKey = threadsByKey.entries.minByOrNull { it.value.latestTimestamp }?.key
            if (oldestKey != null) {
                threadsByKey.remove(oldestKey)
                inlineBitmapsByKey.remove(oldestKey)
            }
        }
        threadsByKey[thread.notificationKey] = thread
        if (inlineBitmap != null && !inlineBitmap.isRecycled) {
            inlineBitmapsByKey[thread.notificationKey] = inlineBitmap
        }
    }

    fun removeByKey(notificationKey: String?) {
        if (notificationKey.isNullOrBlank()) return
        threadsByKey.remove(notificationKey)
        inlineBitmapsByKey.remove(notificationKey)
    }

    fun findBestThreadForSender(senderOrGroupQuery: String): CachedWhatsAppThread? {
        val clean = normalizeSenderName(senderOrGroupQuery).lowercase()
        if (clean.isBlank()) return null
        val all = threadsByKey.values.sortedByDescending { it.latestTimestamp }
        return all.firstOrNull {
            normalizeSenderName(it.sender).equals(clean, ignoreCase = true) ||
                normalizeSenderName(it.conversationTitle).equals(clean, ignoreCase = true)
        } ?: all.firstOrNull {
            normalizeSenderName(it.sender).lowercase().contains(clean) ||
                normalizeSenderName(it.conversationTitle).lowercase().contains(clean) ||
                clean.contains(normalizeSenderName(it.sender).lowercase())
        }
    }

    fun getAllThreads(): List<CachedWhatsAppThread> =
        threadsByKey.values.sortedByDescending { it.latestTimestamp }

    fun getInlineBitmap(notificationKey: String?): Bitmap? {
        if (notificationKey.isNullOrBlank()) return null
        return inlineBitmapsByKey[notificationKey]?.takeIf { !it.isRecycled }
    }

    fun clear() {
        threadsByKey.clear()
        inlineBitmapsByKey.clear()
    }

    fun normalizeSenderName(raw: String): String {
        return raw
            .replace(Regex("\\(\\d+\\s+messages?\\)", RegexOption.IGNORE_CASE), "")
            .replace(Regex("^WhatsApp\\s*[:\\-]?\\s*", RegexOption.IGNORE_CASE), "")
            .substringBefore(":")
            .trim()
            .ifBlank { raw.trim() }
    }

    fun detectMediaTypeFromText(text: String, mimeType: String? = null): String? {
        val mime = mimeType?.lowercase().orEmpty()
        if (mime.startsWith("image/")) return "PHOTO"
        if (mime.startsWith("video/")) return "VIDEO"
        if (mime.startsWith("audio/")) return "AUDIO"
        if (mime.isNotBlank() && mime != "text/plain") return "MEDIA"

        val lower = text.trim().lowercase()
        return when {
            lower == "photo" ||
                lower.startsWith("📷") ||
                lower.contains("📷 photo") ||
                lower.contains("sent a photo") ||
                lower.contains("sent an image") ||
                Regex("^(\\d+\\s+)?photos?$").matches(lower) -> "PHOTO"
            lower == "gif" || lower.contains("👾 gif") || lower.contains("gif") && lower.length <= 12 -> "GIF"
            lower == "sticker" || lower.contains("sticker") && lower.length <= 16 -> "STICKER"
            lower == "video" || lower.startsWith("🎥") || lower.contains("🎥 video") || lower.contains("sent a video") -> "VIDEO"
            lower.startsWith("🎤") || lower.contains("voice message") || lower.contains("🎵 audio") -> "AUDIO"
            lower.startsWith("📄") || lower.endsWith(".pdf") || lower.contains("document") && lower.length <= 24 -> "DOCUMENT"
            else -> null
        }
    }
}
