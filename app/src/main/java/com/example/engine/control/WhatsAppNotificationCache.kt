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
    val latestTimestamp: Long = System.currentTimeMillis(),
    val packageName: String = "com.whatsapp",
    val appName: String = "WhatsApp",
    val contentHash: String = ""
) {
    val canInlineReply: Boolean
        get() = remoteInputAction?.remoteInputs?.isNotEmpty() == true && remoteInputAction.actionIntent != null
}

private data class RecentNotificationFingerprint(
    val contentHash: String,
    val postTime: Long,
    val recordedAtMs: Long
)

/**
 * In-memory runtime cache of active StatusBarNotification capabilities across WhatsApp and
 * user-approved messaging apps:
 * - MessagingStyle messages and plain/bigText fallbacks
 * - Live Notification.Action + RemoteInput inline reply PendingIntents
 * - Duplicate & notification-update tracking
 * - Media URI / Bitmap availability
 *
 * Android does not persist PendingIntents across process death; this cache mirrors live SBNs cleanly.
 */
object WhatsAppNotificationCache {

    private const val MAX_CACHED_THREADS = 80
    private const val DUPLICATE_WINDOW_MS = 15_000L

    private val threadsByKey = ConcurrentHashMap<String, CachedWhatsAppThread>()
    private val inlineBitmapsByKey = ConcurrentHashMap<String, Bitmap>()
    private val recentFingerprintsBySignature = ConcurrentHashMap<String, RecentNotificationFingerprint>()

    enum class IngestionStatus {
        NEW,
        UPDATED,
        DUPLICATE_IGNORED
    }

    fun computeContentHash(packageName: String, sender: String, messages: List<String>): String {
        val body = messages.joinToString("|") { it.trim() }
        return "${packageName.lowercase()}|${normalizeSenderName(sender).lowercase()}|$body".hashCode().toString()
    }

    /**
     * Inserts or updates a live notification thread while classifying whether it is NEW, UPDATED,
     * or an exact DUPLICATE that should not be re-announced or re-logged.
     */
    fun putThreadWithStatus(
        thread: CachedWhatsAppThread,
        inlineBitmap: Bitmap? = null,
        nowMs: Long = System.currentTimeMillis()
    ): IngestionStatus {
        val effectiveHash = thread.contentHash.ifBlank {
            computeContentHash(
                thread.packageName,
                thread.sender,
                thread.messages.map { it.text }
            )
        }
        val normalizedThread = if (thread.contentHash.isBlank()) {
            thread.copy(contentHash = effectiveHash)
        } else {
            thread
        }

        val existing = threadsByKey[normalizedThread.notificationKey]
        val contentSig = "${normalizedThread.packageName}|${normalizeSenderName(normalizedThread.sender).lowercase()}|$effectiveHash"
        val recentSig = recentFingerprintsBySignature[contentSig]

        val status = when {
            existing != null && existing.contentHash == effectiveHash -> IngestionStatus.DUPLICATE_IGNORED
            recentSig != null && (nowMs - recentSig.recordedAtMs) < DUPLICATE_WINDOW_MS -> IngestionStatus.DUPLICATE_IGNORED
            existing != null -> IngestionStatus.UPDATED
            else -> IngestionStatus.NEW
        }

        if (threadsByKey.size >= MAX_CACHED_THREADS && !threadsByKey.containsKey(normalizedThread.notificationKey)) {
            val oldestKey = threadsByKey.entries.minByOrNull { it.value.latestTimestamp }?.key
            if (oldestKey != null) {
                threadsByKey.remove(oldestKey)
                inlineBitmapsByKey.remove(oldestKey)
            }
        }
        threadsByKey[normalizedThread.notificationKey] = normalizedThread
        if (inlineBitmap != null && !inlineBitmap.isRecycled) {
            inlineBitmapsByKey[normalizedThread.notificationKey] = inlineBitmap
        }
        recentFingerprintsBySignature[contentSig] = RecentNotificationFingerprint(
            contentHash = effectiveHash,
            postTime = normalizedThread.latestTimestamp,
            recordedAtMs = nowMs
        )
        if (recentFingerprintsBySignature.size > 160) {
            val expired = recentFingerprintsBySignature.entries
                .filter { (nowMs - it.value.recordedAtMs) > DUPLICATE_WINDOW_MS * 4 }
                .map { it.key }
            expired.forEach { recentFingerprintsBySignature.remove(it) }
        }
        return status
    }

    fun putThread(thread: CachedWhatsAppThread, inlineBitmap: Bitmap? = null) {
        putThreadWithStatus(thread, inlineBitmap)
    }

    fun removeByKey(notificationKey: String?) {
        if (notificationKey.isNullOrBlank()) return
        threadsByKey.remove(notificationKey)
        inlineBitmapsByKey.remove(notificationKey)
    }

    fun findByKey(notificationKey: String?): CachedWhatsAppThread? {
        if (notificationKey.isNullOrBlank()) return null
        return threadsByKey[notificationKey]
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
        recentFingerprintsBySignature.clear()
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
