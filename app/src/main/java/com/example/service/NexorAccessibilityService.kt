package com.example.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.text.TextUtils
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference

class NexorAccessibilityService : AccessibilityService() {
    private val tag = "NexorAccessibility"

    companion object {
        private const val TAG = "NexorAccessibility"

        @Volatile
        private var serviceRef: WeakReference<NexorAccessibilityService>? = null

        private val _isServiceConnected = MutableStateFlow(false)
        val isServiceConnected: StateFlow<Boolean> = _isServiceConnected.asStateFlow()

        private val _lastConnectedAtMs = MutableStateFlow(0L)
        val lastConnectedAtMs: StateFlow<Long> = _lastConnectedAtMs.asStateFlow()

        fun componentName(context: Context): ComponentName =
            ComponentName(context.applicationContext, NexorAccessibilityService::class.java)

        /**
         * Live binder check indicating whether Android has bound this AccessibilityService process.
         */
        fun isServiceEnabled(): Boolean = serviceRef?.get() != null && _isServiceConnected.value

        /**
         * Authoritative system-level check verifying whether NEXOR AccessibilityService is enabled
         * via AccessibilityManager and Settings.Secure component matching.
         */
        fun isEnabledInSystemSettings(context: Context): Boolean {
            val appContext = context.applicationContext
            val expectedComponent = componentName(appContext)
            val expectedFlattened = expectedComponent.flattenToString()
            val expectedShort = expectedComponent.flattenToShortString()

            val am = appContext.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
            if (am != null) {
                try {
                    val enabledServices = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                    val matched = enabledServices.any { info ->
                        val svcInfo = info.resolveInfo?.serviceInfo
                        val idMatches = info.id == expectedFlattened || info.id == expectedShort
                        val pkgClsMatches = svcInfo != null &&
                            svcInfo.packageName == expectedComponent.packageName &&
                            svcInfo.name == expectedComponent.className
                        idMatches || pkgClsMatches
                    }
                    if (matched) return true
                } catch (e: Exception) {
                    Log.w(TAG, "AccessibilityManager query failed: ${e.message}")
                }
            }

            // Cross-check Settings.Secure (only if master accessibility toggle is enabled)
            return isListedInSecureSettings(appContext, expectedComponent)
        }

        internal fun isListedInSecureSettings(context: Context, expectedComponent: ComponentName): Boolean {
            val accessibilityEnabled = try {
                Settings.Secure.getInt(context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0)
            } catch (_: Exception) {
                0
            }
            if (accessibilityEnabled != 1) return false

            val raw = try {
                Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            } catch (_: Exception) {
                null
            } ?: return false
            if (raw.isBlank()) return false

            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(raw)
            while (splitter.hasNext()) {
                val entry = splitter.next().trim()
                if (entry.isEmpty()) continue
                val parsed = ComponentName.unflattenFromString(entry)
                if (parsed != null && parsed == expectedComponent) return true
            }
            return false
        }

        fun performNavigationAction(globalAction: Int): Boolean {
            val service = serviceRef?.get() ?: return false
            return try {
                service.performGlobalAction(globalAction)
            } catch (_: Exception) {
                false
            }
        }

        fun lockScreen(): Boolean {
            if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.P) return false
            return performNavigationAction(GLOBAL_ACTION_LOCK_SCREEN)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        serviceRef = WeakReference(this)
        _isServiceConnected.value = true
        _lastConnectedAtMs.value = System.currentTimeMillis()
        Log.d(tag, "Accessibility service connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        // Reserved strictly for user-authorized UI navigation actions; never scrapes screen content
    }

    override fun onInterrupt() {
        Log.d(tag, "Accessibility service interrupted")
    }

    override fun onUnbind(intent: Intent?): Boolean {
        if (serviceRef?.get() === this) {
            serviceRef = null
        }
        _isServiceConnected.value = false
        Log.w(tag, "Accessibility service unbound")
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (serviceRef?.get() === this) {
            serviceRef = null
        }
        _isServiceConnected.value = false
        super.onDestroy()
    }
}
