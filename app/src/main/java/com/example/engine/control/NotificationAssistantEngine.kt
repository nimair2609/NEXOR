package com.example.engine.control

import android.app.KeyguardManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import com.example.data.repository.NexorSettings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Calendar
import java.util.Locale
import java.util.regex.Pattern

data class IncomingNotificationEvent(
    val notificationKey: String,
    val packageName: String,
    val appName: String,
    val sender: String,
    val conversationTitle: String,
    val messageText: String,
    val postTime: Long,
    val isWhatsApp: Boolean,
    val isUpdate: Boolean,
    val canInlineReply: Boolean
)

data class ActiveNotificationContext(
    val notificationKey: String,
    val packageName: String,
    val appName: String,
    val sender: String,
    val conversationTitle: String,
    val messageText: String,
    val canInlineReply: Boolean,
    val receivedAtMs: Long,
    val awaitingReplyBody: Boolean = false,
    val pendingReplyDraft: String? = null
)

data class AnnouncementDecision(
    val shouldAnnounce: Boolean,
    val blockedReason: String? = null,
    val announcementText: String = ""
)

data class VerifiedRemoteReplyOutcome(
    val sent: Boolean,
    val supportsDirectReply: Boolean,
    val verifiedByPendingIntentCallback: Boolean,
    val summary: String
)

/**
 * Deterministic security classifier that protects OTPs, verification codes, banking alerts,
 * and sensitive financial messages from being cached, logged, or read aloud by default.
 */
object SensitiveNotificationClassifier {
    private val fourToEightDigitCodePattern = Pattern.compile("\\b\\d{4,8}\\b")

    private val sensitiveKeywords = listOf(
        "otp",
        "one time password",
        "one-time password",
        "verification code",
        "security code",
        "auth code",
        "login code",
        "passcode",
        "cvv",
        "mpin",
        "tpin",
        "upi pin",
        "atm pin",
        "debited",
        "credited",
        "transaction alert",
        "available balance",
        "avl bal",
        "a/c ",
        "account balance",
        "netbanking",
        "imps",
        "neft",
        "rtgs",
        "bank",
        "hdfc",
        "icici",
        "sbi",
        "axis bank",
        "kotak"
    )

    fun isSensitive(title: String, text: String, packageName: String = ""): Boolean {
        val combined = "$title $text".lowercase(Locale.ROOT)
        if (sensitiveKeywords.any { combined.contains(it) }) {
            return true
        }
        val pkgLower = packageName.lowercase(Locale.ROOT)
        if (pkgLower.contains("bank") || pkgLower.contains("upi") || pkgLower.contains("paytm") || pkgLower.contains("phonepe")) {
            if (fourToEightDigitCodePattern.matcher(combined).find() || combined.contains("rs.") || combined.contains("inr") || combined.contains("₹")) {
                return true
            }
        }
        return fourToEightDigitCodePattern.matcher(text).find()
    }
}

/**
 * Coordinates real-time notification events, privacy gates (lockscreen, DND, quiet hours, OTP block),
 * voice follow-up state ("Read it", "Reply", "Tell him ...", "Ignore", "Don't disturb me"),
 * and verified RemoteInput reply execution using the original notification's PendingIntent.
 */
object NotificationAssistantEngine {
    private const val TAG = "NotificationAssistant"

    private val _incomingEvents = MutableSharedFlow<IncomingNotificationEvent>(extraBufferCapacity = 24)
    val incomingEvents: SharedFlow<IncomingNotificationEvent> = _incomingEvents.asSharedFlow()

    private val _activeContext = MutableStateFlow<ActiveNotificationContext?>(null)
    val activeContext: StateFlow<ActiveNotificationContext?> = _activeContext.asStateFlow()

    private val _unreadQueue = MutableStateFlow<List<ActiveNotificationContext>>(emptyList())
    val unreadQueue: StateFlow<List<ActiveNotificationContext>> = _unreadQueue.asStateFlow()

    @Volatile
    private var readingActive: Boolean = false

    fun isPackageApproved(packageName: String, settings: NexorSettings): Boolean {
        val pkg = packageName.trim()
        if (pkg.isBlank()) return false
        val isWhatsApp = pkg == "com.whatsapp" || pkg == "com.whatsapp.w4b"
        if (isWhatsApp && !settings.readWhatsAppNotifications) return false
        val approved = settings.approvedNotificationPackages
        return approved.isEmpty() || pkg in approved || (isWhatsApp && settings.readWhatsAppNotifications)
    }

    fun evaluateAnnouncementPolicy(
        context: Context,
        event: IncomingNotificationEvent,
        settings: NexorSettings,
        currentHour24: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    ): AnnouncementDecision {
        if (!settings.realTimeNotificationVoiceAnnounce) {
            return AnnouncementDecision(false, "Real-time voice notification announcements are disabled.")
        }
        if (settings.filterOtpNotifications &&
            SensitiveNotificationClassifier.isSensitive(event.sender, event.messageText, event.packageName)
        ) {
            return AnnouncementDecision(false, "Filtered sensitive/OTP/banking alert.")
        }
        if (settings.respectDndForNotifications) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            val filter = try {
                nm?.currentInterruptionFilter ?: NotificationManager.INTERRUPTION_FILTER_ALL
            } catch (_: Exception) {
                NotificationManager.INTERRUPTION_FILTER_ALL
            }
            if (filter != NotificationManager.INTERRUPTION_FILTER_ALL &&
                filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
            ) {
                return AnnouncementDecision(false, "Android Do Not Disturb mode is active.")
            }
        }
        if (!settings.readNotificationsOnLockscreen) {
            val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            val locked = try {
                km?.isDeviceLocked == true
            } catch (_: Exception) {
                false
            }
            if (locked) {
                return AnnouncementDecision(false, "Lock-screen privacy enabled while device is locked.")
            }
        }
        if (isWithinQuietHours(currentHour24, settings)) {
            return AnnouncementDecision(false, "Quiet hours active.")
        }

        val appLabel = event.appName.ifBlank { "app" }
        val senderLabel = event.sender.ifBlank { "someone" }
        val announcement = "Hi Boss, you have a new $appLabel message from $senderLabel. Would you like me to read it or reply?"
        return AnnouncementDecision(
            shouldAnnounce = true,
            announcementText = announcement
        )
    }

    private fun isWithinQuietHours(hour24: Int, settings: NexorSettings): Boolean {
        if (!settings.quietHoursEnabled) return false
        val start = settings.quietHoursStartHour
        val end = settings.quietHoursEndHour
        return if (start == end) {
            false
        } else if (start < end) {
            hour24 in start until end
        } else {
            hour24 >= start || hour24 < end
        }
    }

    fun publishIncomingEvent(event: IncomingNotificationEvent) {
        val ctx = ActiveNotificationContext(
            notificationKey = event.notificationKey,
            packageName = event.packageName,
            appName = event.appName,
            sender = event.sender,
            conversationTitle = event.conversationTitle,
            messageText = event.messageText,
            canInlineReply = event.canInlineReply,
            receivedAtMs = event.postTime,
            awaitingReplyBody = false,
            pendingReplyDraft = null
        )
        _activeContext.value = ctx
        enqueueChronological(ctx)
        _incomingEvents.tryEmit(event)
    }

    private fun enqueueChronological(ctx: ActiveNotificationContext) {
        val filtered = _unreadQueue.value.filterNot { it.notificationKey == ctx.notificationKey }
        val updated = (filtered + ctx).sortedBy { it.receivedAtMs }.takeLast(40)
        _unreadQueue.value = updated
    }

    fun getUnreadQueueCount(): Int = _unreadQueue.value.size

    fun advanceToNextUnread(): ActiveNotificationContext? {
        val list = _unreadQueue.value.sortedBy { it.receivedAtMs }
        if (list.isEmpty()) {
            _activeContext.value = null
            readingActive = false
            return null
        }
        val currentKey = _activeContext.value?.notificationKey
        val next = if (currentKey != null && list.any { it.notificationKey == currentKey }) {
            val remaining = list.filterNot { it.notificationKey == currentKey }
            _unreadQueue.value = remaining
            remaining.firstOrNull()
        } else {
            val head = list.first()
            _unreadQueue.value = list.drop(1)
            head
        }
        _activeContext.value = next
        readingActive = next != null
        return next
    }

    fun readFullActiveMessage(): String? {
        val ctx = _activeContext.value ?: _unreadQueue.value.minByOrNull { it.receivedAtMs } ?: return null
        _activeContext.value = ctx
        readingActive = true
        val thread = WhatsAppNotificationCache.findByKey(ctx.notificationKey)
        return if (thread != null && thread.messages.size > 1) {
            val allLines = thread.messages.joinToString(". ") { msg ->
                if (thread.isGroup && msg.sender.isNotBlank()) "${msg.sender}: ${msg.text}" else msg.text
            }
            "Full conversation from ${ctx.sender} on ${ctx.appName}: $allLines"
        } else {
            "Message from ${ctx.sender} on ${ctx.appName}: ${ctx.messageText}"
        }
    }

    fun stopReadingAndClearCursor(): Int {
        readingActive = false
        val remaining = _unreadQueue.value.size
        _activeContext.value = null
        return remaining
    }

    fun isCurrentlyReadingQueue(): Boolean = readingActive

    fun clearQueueForTests() {
        _unreadQueue.value = emptyList()
        _activeContext.value = null
        readingActive = false
    }

    fun setActiveContext(context: ActiveNotificationContext?) {
        _activeContext.value = context
    }

    fun markAwaitingReplyBody(awaiting: Boolean = true) {
        _activeContext.value = _activeContext.value?.copy(
            awaitingReplyBody = awaiting,
            pendingReplyDraft = if (awaiting) null else _activeContext.value?.pendingReplyDraft
        )
    }

    fun setPendingReplyDraft(draftText: String?) {
        _activeContext.value = _activeContext.value?.copy(
            awaitingReplyBody = false,
            pendingReplyDraft = draftText
        )
    }

    fun clearActiveContext() {
        val currentKey = _activeContext.value?.notificationKey
        if (currentKey != null) {
            _unreadQueue.value = _unreadQueue.value.filterNot { it.notificationKey == currentKey }
        }
        _activeContext.value = null
        readingActive = false
    }

    /**
     * Dispatches a reply strictly through the live notification's original RemoteInput + PendingIntent
     * and attaches PendingIntent.OnFinished so we know whether Android accepted and executed it.
     */
    suspend fun dispatchRemoteInputReply(
        context: Context,
        notificationKey: String?,
        senderQuery: String,
        replyText: String
    ): VerifiedRemoteReplyOutcome {
        val cleanReply = replyText.trim()
        if (cleanReply.isBlank()) {
            return VerifiedRemoteReplyOutcome(
                sent = false,
                supportsDirectReply = false,
                verifiedByPendingIntentCallback = false,
                summary = "Reply text cannot be empty, Boss."
            )
        }

        val thread = WhatsAppNotificationCache.findByKey(notificationKey)
            ?: WhatsAppNotificationCache.findBestThreadForSender(senderQuery)

        if (thread == null) {
            return VerifiedRemoteReplyOutcome(
                sent = false,
                supportsDirectReply = false,
                verifiedByPendingIntentCallback = false,
                summary = "Boss, I couldn't find an active notification handle for $senderQuery. The notification may have been dismissed."
            )
        }

        val action = thread.remoteInputAction
        val remoteInputs = action?.remoteInputs
        val pendingIntent = action?.actionIntent
        if (action == null || remoteInputs == null || remoteInputs.isEmpty() || pendingIntent == null) {
            return VerifiedRemoteReplyOutcome(
                sent = false,
                supportsDirectReply = false,
                verifiedByPendingIntentCallback = false,
                summary = "Boss, ${thread.appName} does not support inline direct replies on this notification from ${thread.sender}."
            )
        }

        return try {
            val fillIntent = Intent()
            val resultsBundle = Bundle()
            remoteInputs.forEach { remoteInput ->
                resultsBundle.putCharSequence(remoteInput.resultKey, cleanReply)
            }
            RemoteInput.addResultsToIntent(remoteInputs, fillIntent, resultsBundle)

            val callbackSignal = CompletableDeferred<Int>()
            val onFinished = PendingIntent.OnFinished { _, _, resultCode, _, _ ->
                callbackSignal.complete(resultCode)
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                pendingIntent.send(context, 0, fillIntent, onFinished, null)
            } else {
                pendingIntent.send(context, 0, fillIntent, onFinished, null)
            }

            val callbackResult = withTimeoutOrNull(350L) { callbackSignal.await() }
            val callbackVerified = callbackResult != null
            val verificationNote = if (callbackVerified) {
                "Android confirmed PendingIntent completion (code $callbackResult)."
            } else {
                "Android accepted the RemoteInput PendingIntent; ${thread.appName} handles background send delivery."
            }
            VerifiedRemoteReplyOutcome(
                sent = true,
                supportsDirectReply = true,
                verifiedByPendingIntentCallback = callbackVerified,
                summary = "Boss, I sent your reply \"$cleanReply\" to ${thread.sender} on ${thread.appName}. $verificationNote"
            )
        } catch (ce: PendingIntent.CanceledException) {
            Log.w(TAG, "PendingIntent canceled for ${thread.appName}/${thread.sender}: ${ce.message}")
            VerifiedRemoteReplyOutcome(
                sent = false,
                supportsDirectReply = true,
                verifiedByPendingIntentCallback = false,
                summary = "Boss, the notification reply handle for ${thread.sender} on ${thread.appName} expired before sending."
            )
        } catch (e: Exception) {
            Log.e(TAG, "RemoteInput send failed: ${e.message}", e)
            VerifiedRemoteReplyOutcome(
                sent = false,
                supportsDirectReply = true,
                verifiedByPendingIntentCallback = false,
                summary = "Boss, couldn't dispatch the reply to ${thread.sender} (${e.message ?: "unknown error"})."
            )
        }
    }
}
