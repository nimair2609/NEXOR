package com.example.service

import android.accessibilityservice.AccessibilityService
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class NexorAccessibilityService : AccessibilityService() {
    private val TAG = "NexorAccessibility"

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        // Optional automation assistance for WhatsApp UI interaction when explicitly permitted by user
    }

    override fun onInterrupt() {
        Log.d(TAG, "Accessibility service interrupted")
    }
}
