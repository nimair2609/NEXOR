package com.example.service

import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.text.TextUtils
import android.util.Log
import com.example.NexorApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.regex.Pattern

class NexorNotificationListenerService : NotificationListenerService() {
    private val tag = "NexorNotifListener"
    private val serviceJob = SupervisorJob()
    private val scope = CoroutineScope(Dispatchers.IO + serviceJob)

    private val otpPattern = Pattern.compile("\\b\\d{4,8}\\b")

    companion object {
        private const val TAG = "NexorNotifListener"

        private val _isListenerConnected = MutableStateFlow(false)
        val isListenerConnected: StateFlow<Boolean> = _isListenerConnected.asStateFlow()

        private val _lastConnectedAtMs = MutableStateFlow(0L)
        val lastConnectedAtMs: StateFlow<Long> = _lastConnectedAtMs.asStateFlow()

        fun componentName(context: Context): ComponentName =
            ComponentName(context.applicationContext, NexorNotificationListenerService::class.java)

        /**
         * Verifies Notification Listener permission directly with Android NotificationManager (API 27+)
         * and falls back to strict ComponentName parsing of ENABLED_NOTIFICATION_LISTENERS on older APIs.
         */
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

        /**
         * Requests Android to rebind the NotificationListenerService when access IS granted in system settings
         * but the service connection dropped (e.g., after app upgrade, ColorOS process kill, or reboot).
         */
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

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        if (sbn == null) return

        val pkgName = sbn.packageName ?: return
        // Skip NEXOR's own notifications and non-message ongoing/system chrome
        if (pkgName == packageName) return
        val flags = sbn.notification.flags
        if ((flags and Notification.FLAG_ONGOING_EVENT) != 0 ||
            (flags and Notification.FLAG_FOREGROUND_SERVICE) != 0
        ) {
            return
        }

        val isWhatsApp = pkgName == "com.whatsapp" || pkgName == "com.whatsapp.w4b"
        val extras = sbn.notification.extras ?: return
        val title = extras.getString(Notification.EXTRA_TITLE)
            ?: extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
            ?: ""
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""

        if (title.isBlank() && text.isBlank()) return

        scope.launch {
            val app = application as? NexorApplication ?: return@launch
            val settings = app.preferencesRepository.settingsFlow.first()

            if (isWhatsApp && !settings.readWhatsAppNotifications) {
                return@launch
            }

            // Filter sensitive OTP and banking notifications for privacy
            if (settings.filterOtpNotifications) {
                val lower = "$title $text".lowercase()
                if (lower.contains("otp") ||
                    lower.contains("verification code") ||
                    lower.contains("bank") ||
                    otpPattern.matcher(text).find()
                ) {
                    Log.d(tag, "Sensitive OTP/bank notification filtered out for privacy.")
                    return@launch
                }
            }

            val pm = packageManager
            val appLabel = try {
                val appInfo = pm.getApplicationInfo(pkgName, 0)
                pm.getApplicationLabel(appInfo).toString()
            } catch (_: Exception) {
                pkgName
            }

            app.notificationRepository.recordNotification(
                packageName = pkgName,
                appName = appLabel,
                title = title,
                text = text,
                isWhatsApp = isWhatsApp
            )
        }
    }

    override fun onDestroy() {
        _isListenerConnected.value = false
        scope.cancel()
        super.onDestroy()
    }
}
