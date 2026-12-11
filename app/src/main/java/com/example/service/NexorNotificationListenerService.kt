package com.example.service

import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Parcelable
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.text.TextUtils
import android.util.Log
import com.example.NexorApplication
import com.example.data.repository.NexorSettings
import com.example.engine.control.CachedWhatsAppMsg
import com.example.engine.control.CachedWhatsAppThread
import com.example.engine.control.IncomingNotificationEvent
import com.example.engine.control.NotificationAssistantEngine
import com.example.engine.control.SensitiveNotificationClassifier
import com.example.engine.control.WhatsAppNotificationCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class NexorNotificationListenerService : NotificationListenerService() {
    private val tag = "NexorNotifListener"
    private val serviceJob = SupervisorJob()
    private val scope = CoroutineScope(Dispatchers.IO + serviceJob)

    companion object {
        private const val TAG = "NexorNotifListener"

        private val _isListenerConnected = MutableStateFlow(false)
        val isListenerConnected: StateFlow<Boolean> = _isListenerConnected.asStateFlow()

        private val _lastConnectedAtMs = MutableStateFlow(0L)
        val lastConnectedAtMs: StateFlow<Long> = _lastConnectedAtMs.asStateFlow()

        fun componentName(context: Context): ComponentName =
            ComponentName(context.applicationContext, NexorNotificationListenerService::class.java)

        fun isAccessGrantedBySystem(context: Context): Boolean {
            val appContext = context.applicationContext
            val component = componentName(appContext)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                if (nm != null) {
                    return try {
                        nm.isNotificationListenerAccessGranted(component)
                    } catch (e: Exception) {
                        Log.w(TAG, "NotificationManager access check failed: ${e.message}")
                        isListedInSecureSettings(appContext, component)
                    }
                }
            }
            return isListedInSecureSettings(appContext, component)
        }

        internal fun isListedInSecureSettings(context: Context, component: ComponentName): Boolean {
            val raw = try {
                Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
            } catch (_: Exception) {
                null
            } ?: return false
            if (raw.isBlank()) return false
            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(raw)
            while (splitter.hasNext()) {
                val item = splitter.next().trim()
                if (item.isEmpty()) continue
                val parsed = ComponentName.unflattenFromString(item)
                if (parsed != null && parsed == component) return true
            }
            return false
        }

        fun requestRebindIfPermitted(context: Context): Boolean {
            if (!isAccessGrantedBySystem(context)) return false
            if (_isListenerConnected.value) return true
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                try {
                    requestRebind(componentName(context))
                    true
                } catch (e: Exception) {
                    Log.w(TAG, "requestRebind failed: ${e.message}")
                    false
                }
            } else {
                false
            }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        _isListenerConnected.value = true
        _lastConnectedAtMs.value = System.currentTimeMillis()
        Log.d(tag, "Notification listener connected by Android system.")
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        _isListenerConnected.value = false
        Log.w(tag, "Notification listener disconnected; requesting rebind if still granted.")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isAccessGrantedBySystem(this)) {
            try {
                requestRebind(componentName(this))
            } catch (e: Exception) {
                Log.w(tag, "Rebind request in onListenerDisconnected failed: ${e.message}")
            }
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        super.onNotificationRemoved(sbn)
        val removedKey = sbn?.key
        WhatsAppNotificationCache.removeByKey(removedKey)
        if (!removedKey.isNullOrBlank() &&
            NotificationAssistantEngine.activeContext.value?.notificationKey == removedKey
        ) {
            NotificationAssistantEngine.clearActiveContext()
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        if (sbn == null) return
        scope.launch {
            val app = application as? NexorApplication ?: return@launch
            val settings = app.preferencesRepository.settingsFlow.first()
            ingestStatusBarNotification(sbn, settings, app)
        }
    }

    /**
     * Synchronously parses, sensitivity-filters, deduplicates, caches, persists, and emits
     * [IncomingNotificationEvent] for WhatsApp and user-approved applications.
     * Callable directly from Robolectric JVM tests with synthetic [StatusBarNotification] payloads.
     */
    internal suspend fun ingestStatusBarNotification(
        sbn: StatusBarNotification,
        settings: NexorSettings,
        appOverride: NexorApplication? = application as? NexorApplication,
        appLabelOverride: String? = null
    ): IncomingNotificationEvent? {
        val pkgName = sbn.packageName ?: return null
        if (pkgName == packageName) return null
        val notification = sbn.notification ?: return null
        val flags = notification.flags
        if ((flags and Notification.FLAG_ONGOING_EVENT) != 0 ||
            (flags and Notification.FLAG_FOREGROUND_SERVICE) != 0
        ) {
            return null
        }

        val isWhatsApp = pkgName == "com.whatsapp" || pkgName == "com.whatsapp.w4b"
        if (!NotificationAssistantEngine.isPackageApproved(pkgName, settings)) {
            return null
        }

        val extras = notification.extras ?: return null

        // Avoid ingesting synthetic WhatsApp group summary banners ("3 messages from 2 chats")
        // when Android also delivers the individual child conversation notifications.
        if (isWhatsApp && (flags and Notification.FLAG_GROUP_SUMMARY) != 0) {
            val summaryTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
            val summaryText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
            if (summaryTitle.equals("WhatsApp", ignoreCase = true) ||
                summaryText.contains("messages from", ignoreCase = true) ||
                summaryText.contains("new messages", ignoreCase = true)
            ) {
                return null
            }
        }

        val rawTitle = extras.getString(Notification.EXTRA_TITLE)
            ?: extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
            ?: ""
        val rawText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString() ?: ""
        val convTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString() ?: ""
        val isGroup = extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false)

        val messagingMessages = extractMessagingStyleMessages(extras, rawTitle, sbn.postTime)
        val primaryText = when {
            messagingMessages.isNotEmpty() -> messagingMessages.last().text
            bigText.isNotBlank() -> bigText
            else -> rawText
        }

        if (rawTitle.isBlank() && primaryText.isBlank() && messagingMessages.isEmpty()) return null

        // Enforce strict privacy filtering BEFORE caching, DB write, or voice announcement
        if (settings.filterOtpNotifications &&
            SensitiveNotificationClassifier.isSensitive(rawTitle, primaryText, pkgName)
        ) {
            Log.d(tag, "Sensitive OTP/banking notification blocked before cache/DB/TTS for $pkgName.")
            return null
        }

        val normalizedSender = WhatsAppNotificationCache.normalizeSenderName(
            convTitle.ifBlank { rawTitle }
        )

        val inlineBitmap = extractInlinePictureBitmap(extras)
        val remoteInputAction = notification.actions?.firstOrNull { action ->
            !action.remoteInputs.isNullOrEmpty() && action.actionIntent != null
        }

        val latestMsgMediaType = messagingMessages.lastOrNull()?.mediaType
            ?: WhatsAppNotificationCache.detectMediaTypeFromText(primaryText)
            ?: if (inlineBitmap != null) "PHOTO" else null
        val accessibleUri = messagingMessages.lastOrNull { !it.mediaUriString.isNullOrBlank() }?.mediaUriString

        val appLabel = appLabelOverride ?: resolveAppLabel(pkgName)
        val notificationKey = sbn.key ?: "${pkgName}_${normalizedSender}_${sbn.id}"

        val cachedMsgs = if (messagingMessages.isNotEmpty()) {
            messagingMessages
        } else {
            listOf(
                CachedWhatsAppMsg(
                    sender = normalizedSender,
                    text = primaryText,
                    timestamp = sbn.postTime,
                    mediaType = latestMsgMediaType,
                    hasInlineBitmap = inlineBitmap != null
                )
            )
        }

        val thread = CachedWhatsAppThread(
            notificationKey = notificationKey,
            sender = normalizedSender,
            conversationTitle = convTitle.ifBlank { rawTitle },
            isGroup = isGroup,
            messages = cachedMsgs,
            remoteInputAction = remoteInputAction,
            hasMedia = latestMsgMediaType != null,
            mediaType = latestMsgMediaType,
            accessibleMediaUriString = accessibleUri,
            hasInlineBitmap = inlineBitmap != null,
            latestTimestamp = sbn.postTime,
            packageName = pkgName,
            appName = appLabel
        )

        val ingestionStatus = WhatsAppNotificationCache.putThreadWithStatus(
            thread = thread,
            inlineBitmap = inlineBitmap
        )
        if (ingestionStatus == WhatsAppNotificationCache.IngestionStatus.DUPLICATE_IGNORED) {
            Log.d(tag, "Duplicate notification ignored ($appLabel / $normalizedSender).")
            return null
        }

        val storedTitle = if (isWhatsApp) normalizedSender else rawTitle.ifBlank { normalizedSender }
        val storedText = if (messagingMessages.isNotEmpty()) {
            val latest = messagingMessages.last()
            if (latest.mediaType != null && !latest.text.contains("photo", ignoreCase = true)) {
                "[${latest.mediaType}] ${latest.text}".trim()
            } else {
                latest.text
            }
        } else {
            primaryText
        }

        appOverride?.notificationRepository?.recordNotification(
            packageName = pkgName,
            appName = appLabel,
            title = storedTitle,
            text = storedText,
            isWhatsApp = isWhatsApp
        )

        val event = IncomingNotificationEvent(
            notificationKey = notificationKey,
            packageName = pkgName,
            appName = appLabel,
            sender = normalizedSender,
            conversationTitle = convTitle.ifBlank { rawTitle },
            messageText = storedText,
            postTime = sbn.postTime,
            isWhatsApp = isWhatsApp,
            isUpdate = ingestionStatus == WhatsAppNotificationCache.IngestionStatus.UPDATED,
            canInlineReply = thread.canInlineReply
        )
        NotificationAssistantEngine.publishIncomingEvent(event)
        return event
    }

    private fun resolveAppLabel(pkgName: String): String {
        val known = when (pkgName) {
            "com.whatsapp", "com.whatsapp.w4b" -> "WhatsApp"
            "com.google.android.apps.messaging" -> "Messages"
            "org.telegram.messenger" -> "Telegram"
            "com.Slack" -> "Slack"
            "com.google.android.gm" -> "Gmail"
            else -> null
        }
        return try {
            val pm = packageManager
            val appInfo = pm.getApplicationInfo(pkgName, 0)
            pm.getApplicationLabel(appInfo).toString().ifBlank { known ?: pkgName }
        } catch (_: Exception) {
            known ?: pkgName
        }
    }

    private fun extractMessagingStyleMessages(
        extras: Bundle,
        fallbackSender: String,
        fallbackTime: Long
    ): List<CachedWhatsAppMsg> {
        val rawParcelables: Array<Parcelable>? = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                extras.getParcelableArray(Notification.EXTRA_MESSAGES, Parcelable::class.java)
            } else {
                @Suppress("DEPRECATION")
                extras.getParcelableArray(Notification.EXTRA_MESSAGES)
            }
        } catch (_: Exception) {
            null
        }
        if (rawParcelables.isNullOrEmpty()) return emptyList()

        return rawParcelables.mapNotNull { item ->
            val bundle = item as? Bundle ?: return@mapNotNull null
            val msgText = bundle.getCharSequence("text")?.toString()?.trim().orEmpty()
            val senderName = bundle.getCharSequence("sender")?.toString()?.trim()
                ?.ifBlank { null }
                ?: bundle.getString("sender_person")?.trim()
                ?: WhatsAppNotificationCache.normalizeSenderName(fallbackSender)
            val time = bundle.getLong("time", fallbackTime)
            val mimeType = bundle.getString("type")
            val uri: Uri? = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    bundle.getParcelable("uri", Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    bundle.getParcelable("uri")
                }
            } catch (_: Exception) {
                null
            }
            val detectedMedia = WhatsAppNotificationCache.detectMediaTypeFromText(msgText, mimeType)
            if (msgText.isBlank() && detectedMedia == null) return@mapNotNull null

            CachedWhatsAppMsg(
                sender = WhatsAppNotificationCache.normalizeSenderName(senderName),
                text = msgText.ifBlank { "[${detectedMedia ?: "MEDIA"}]" },
                timestamp = time,
                mediaType = detectedMedia,
                mediaUriString = uri?.toString()
            )
        }
    }

    private fun extractInlinePictureBitmap(extras: Bundle): Bitmap? {
        return try {
            val bmp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                extras.getParcelable(Notification.EXTRA_PICTURE, Bitmap::class.java)
            } else {
                @Suppress("DEPRECATION")
                extras.getParcelable(Notification.EXTRA_PICTURE)
            }
            if (bmp != null && !bmp.isRecycled && bmp.width > 0 && bmp.height > 0) {
                if (bmp.width > 512 || bmp.height > 512) {
                    val scale = 512f / maxOf(bmp.width, bmp.height)
                    Bitmap.createScaledBitmap(
                        bmp,
                        (bmp.width * scale).toInt().coerceAtLeast(1),
                        (bmp.height * scale).toInt().coerceAtLeast(1),
                        true
                    )
                } else {
                    bmp
                }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    override fun onDestroy() {
        _isListenerConnected.value = false
        scope.cancel()
        super.onDestroy()
    }
}
