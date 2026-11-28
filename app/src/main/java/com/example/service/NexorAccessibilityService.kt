package com.example.service

import android.accessibilityservice.AccessibilityService
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import java.lang.ref.WeakReference

class NexorAccessibilityService : AccessibilityService() {
    private val tag = "NexorAccessibility"

    companion object {
        @Volatile
        private var serviceRef: WeakReference<NexorAccessibilityService>? = null

        fun isServiceEnabled(): Boolean = serviceRef?.get() != null

        fun performNavigationAction(globalAction: Int): Boolean {
            val service = serviceRef?.get() ?: return false
            return try {
                service.performGlobalAction(globalAction)
            } catch (_: Exception) {
                false
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        serviceRef = WeakReference(this)
        Log.d(tag, "Accessibility service connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        // Reserved strictly for user-authorized UI navigation actions
    }

    override fun onInterrupt() {
        Log.d(tag, "Accessibility service interrupted")
    }

    override fun onDestroy() {
        super.onDestroy()
        if (serviceRef?.get() === this) {
            serviceRef = null
        }
    }
}
