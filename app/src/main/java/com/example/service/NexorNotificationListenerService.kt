package com.example.service

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.example.NexorApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.regex.Pattern

class NexorNotificationListenerService : NotificationListenerService() {
    private val TAG = "NexorNotifListener"
    private val serviceJob = SupervisorJob()
    private val scope = CoroutineScope(Dispatchers.IO + serviceJob)

    private val otpPattern = Pattern.compile("\\b\\d{4,8}\\b")

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        if (sbn == null) return

        val pkgName = sbn.packageName ?: return
        val isWhatsApp = pkgName == "com.whatsapp" || pkgName == "com.whatsapp.w4b"

        val extras = sbn.notification.extras ?: return
        val title = extras.getString(Notification.EXTRA_TITLE) ?: extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: ""
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""

        if (title.isBlank() && text.isBlank()) return

        scope.launch {
            val app = application as? NexorApplication ?: return@launch
            val settings = app.preferencesRepository.settingsFlow.first()

            // Check if OTP filter is enabled
            if (settings.filterOtpNotifications) {
                val lower = (title + " " + text).lowercase()
                if (lower.contains("otp") || lower.contains("verification code") || lower.contains("bank") || otpPattern.matcher(text).find()) {
                    Log.d(TAG, "Sensitive OTP/bank notification filtered out for privacy.")
                    return@launch
                }
            }

            if (isWhatsApp && !settings.readWhatsAppNotifications) {
                return@launch
            }

            val pm = packageManager
            val appLabel = try {
                val appInfo = pm.getApplicationInfo(pkgName, 0)
                pm.getApplicationLabel(appInfo).toString()
            } catch (e: Exception) {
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
        super.onDestroy()
        scope.cancel()
    }
}
