package com.example.engine.adapter

import android.accessibilityservice.AccessibilityService
import android.content.Context
import com.example.engine.control.PhoneControlEngine
import com.example.engine.task.AdapterExecutionOutput
import com.example.engine.task.ExecutionAdapter
import com.example.engine.task.TaskExecutionContext
import com.example.engine.task.TaskVerificationStatus
import com.example.engine.task.VerificationOutcome
import com.example.service.NexorAccessibilityService

/**
 * Bounded Accessibility adapter.
 * Strictly prohibits bypassing passwords, PINs, OTPs, payment sheets, or Android permission dialogs.
 */
class AccessibilityUiAdapter(
    private val context: Context,
    private val phoneControl: PhoneControlEngine
) : ExecutionAdapter {

    override val adapterName: String = "AccessibilityUiAdapter"

    override suspend fun execute(
        capabilityId: String,
        params: Map<String, String>,
        context: TaskExecutionContext
    ): AdapterExecutionOutput {
        return when (capabilityId) {
            "accessibility.global_nav" -> {
                val target = (params["target"] ?: "HOME").uppercase().trim()
                val (ok, msg) = phoneControl.navigateDevice(target)
                AdapterExecutionOutput(
                    dispatched = ok,
                    message = msg,
                    outputData = mapOf("target" to target),
                    isManualHandoff = !NexorAccessibilityService.isServiceEnabled() && ok
                )
            }

            "accessibility.ui_interact" -> {
                if (!NexorAccessibilityService.isEnabledInSystemSettings(this.context) ||
                    !NexorAccessibilityService.isServiceEnabled()
                ) {
                    return AdapterExecutionOutput(
                        dispatched = false,
                        message = "NEXOR Accessibility Service isn't enabled yet, Boss. Enable it in Android Accessibility Settings if you want UI navigation assistance."
                    )
                }
                val action = (params["action"] ?: "SCROLL_DOWN").uppercase().trim()
                val globalCode = when (action) {
                    "HOME" -> AccessibilityService.GLOBAL_ACTION_HOME
                    "BACK" -> AccessibilityService.GLOBAL_ACTION_BACK
                    "RECENTS" -> AccessibilityService.GLOBAL_ACTION_RECENTS
                    "NOTIFICATIONS" -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
                    "QUICK_SETTINGS" -> AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS
                    else -> null
                }
                if (globalCode == null) {
                    return AdapterExecutionOutput(
                        dispatched = false,
                        message = "Screen action \"$action\" is limited to safe system navigation actions."
                    )
                }
                val performed = NexorAccessibilityService.performNavigationAction(globalCode)
                AdapterExecutionOutput(
                    dispatched = performed,
                    message = if (performed) "Executed safe UI navigation ($action), Boss." else "Accessibility service could not perform $action right now."
                )
            }

            else -> AdapterExecutionOutput(
                dispatched = false,
                message = "Unsupported accessibility capability: $capabilityId"
            )
        }
    }

    override suspend fun verify(
        capabilityId: String,
        params: Map<String, String>,
        output: AdapterExecutionOutput,
        context: TaskExecutionContext
    ): VerificationOutcome {
        if (!output.dispatched) {
            return VerificationOutcome(
                status = TaskVerificationStatus.VERIFIED_FAILED,
                evidence = output.message
            )
        }
        val activeService = NexorAccessibilityService.isServiceEnabled()
        return VerificationOutcome(
            status = if (activeService || !output.isManualHandoff) {
                TaskVerificationStatus.VERIFIED_SUCCESS
            } else {
                TaskVerificationStatus.LAUNCHED_MANUAL_HANDOFF
            },
            evidence = "AccessibilityServiceConnected=$activeService"
        )
    }
}
