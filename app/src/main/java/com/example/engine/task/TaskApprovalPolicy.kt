package com.example.engine.task

import java.util.concurrent.ConcurrentHashMap

/**
 * Configurable user preferences layered over NEXOR's immutable security boundaries.
 */
data class TaskApprovalPolicy(
    val askBeforeAnsweringCalls: Boolean = true,
    val askBeforeSendingMessages: Boolean = true,
    val askBeforeMakingCalls: Boolean = true,
    val confirmMediumRiskSettings: Boolean = false,
    val confirmCalendarWrites: Boolean = true,
    val allowAccessibilityUiActions: Boolean = false
) {
    /**
     * Immutable safety invariants: user preferences can tighten confirmations, never disable
     * protection for silently sending messages, silently deleting data, or bypassing security/payments.
     */
    fun enforced(): TaskApprovalPolicy = copy(
        // Sending messages & deleting data never run silently without confirmation.
        askBeforeSendingMessages = true
    )

    companion object {
        val DEFAULT = TaskApprovalPolicy()
    }
}

sealed class ApprovalRequirement {
    data object AutoApproved : ApprovalRequirement()
    data class RequiresConfirmation(
        val riskLevel: TaskRiskLevel,
        val reason: String
    ) : ApprovalRequirement()

    data class BlockedBySecurityPolicy(
        val reason: String
    ) : ApprovalRequirement()
}

/**
 * Centralized approval and parameter-freezing engine enforcing [TaskApprovalPolicy]
 * and blocking unsafe operations (e.g. bypassing lockscreens, payments, PINs, or permissions).
 */
class ApprovalEngine(
    initialPolicy: TaskApprovalPolicy = TaskApprovalPolicy.DEFAULT
) {
    @Volatile
    private var policy: TaskApprovalPolicy = initialPolicy.enforced()

    private val approvedSnapshots = ConcurrentHashMap<String, PendingStepApproval>()
    private val blockedProtectedTargets = listOf(
        "password", "passcode", "pin code", "otp", "cvv", "card number",
        "google pay", "phonepe", "paytm", "bhim", "upi pin", "netbanking",
        "checkout", "buy now", "purchase", "confirm payment", "biometric",
        "fingerprint", "allow permission", "grant permission"
    )

    fun updatePolicy(newPolicy: TaskApprovalPolicy) {
        policy = newPolicy.enforced()
    }

    fun currentPolicy(): TaskApprovalPolicy = policy

    fun evaluateStep(
        step: TaskStep,
        descriptor: CapabilityDescriptor,
        resolvedParams: Map<String, String>
    ): ApprovalRequirement {
        val combinedText = buildString {
            append(step.title.lowercase())
            append(' ')
            resolvedParams.values.forEach { append(it.lowercase()).append(' ') }
        }

        // Security guardrail: never allow Accessibility/UI automation near auth, payment, or system permission prompts.
        if (descriptor.id.startsWith("accessibility.") &&
            blockedProtectedTargets.any { combinedText.contains(it) }
        ) {
            return ApprovalRequirement.BlockedBySecurityPolicy(
                "Blocked by NEXOR Security Policy: UI automation cannot interact with passwords, payments, OTPs, or permission prompts."
            )
        }

        if (descriptor.id.startsWith("accessibility.ui") && !policy.allowAccessibilityUiActions) {
            return ApprovalRequirement.BlockedBySecurityPolicy(
                "Optional Accessibility UI interaction is turned off in Settings."
            )
        }

        val effectiveRisk = step.riskOverride ?: descriptor.riskLevel

        // Immutable rules & policy-specific gates
        return when {
            descriptor.isDestructive -> ApprovalRequirement.RequiresConfirmation(
                riskLevel = TaskRiskLevel.HIGH,
                reason = "Deletion or destructive modification requires explicit confirmation."
            )

            descriptor.id in setOf("messaging.send_whatsapp", "messaging.send_sms", "messaging.reply_notification") -> {
                ApprovalRequirement.RequiresConfirmation(
                    riskLevel = TaskRiskLevel.HIGH,
                    reason = "NEXOR never silently sends messages without your approval, Boss."
                )
            }

            descriptor.id == "telecom.place_call" && policy.askBeforeMakingCalls -> {
                ApprovalRequirement.RequiresConfirmation(
                    riskLevel = TaskRiskLevel.HIGH,
                    reason = "Confirm before placing an outgoing call."
                )
            }

            descriptor.id == "telecom.answer_call" && policy.askBeforeAnsweringCalls -> {
                ApprovalRequirement.RequiresConfirmation(
                    riskLevel = TaskRiskLevel.HIGH,
                    reason = "Confirm before answering an incoming call."
                )
            }

            effectiveRisk == TaskRiskLevel.HIGH -> ApprovalRequirement.RequiresConfirmation(
                riskLevel = TaskRiskLevel.HIGH,
                reason = "Externally visible or high-impact operation requires confirmation."
            )

            descriptor.id.startsWith("calendar.") && descriptor.id != "calendar.get_agenda" && policy.confirmCalendarWrites -> {
                ApprovalRequirement.RequiresConfirmation(
                    riskLevel = TaskRiskLevel.MEDIUM,
                    reason = "Confirm before creating or updating calendar entries."
                )
            }

            effectiveRisk == TaskRiskLevel.MEDIUM && policy.confirmMediumRiskSettings -> {
                ApprovalRequirement.RequiresConfirmation(
                    riskLevel = TaskRiskLevel.MEDIUM,
                    reason = "Settings or private content access requires confirmation."
                )
            }

            else -> ApprovalRequirement.AutoApproved
        }
    }

    fun registerPendingApproval(pending: PendingStepApproval): PendingStepApproval {
        approvedSnapshots[pending.approvalId] = pending
        return pending
    }

    fun getPendingApproval(approvalId: String): PendingStepApproval? = approvedSnapshots[approvalId]

    fun consumeApproval(approvalId: String, resolvedParams: Map<String, String>): Boolean {
        val snapshot = approvedSnapshots.remove(approvalId) ?: return false
        // Reject execution if parameters mutated after user saw the approval preview.
        return snapshot.frozenParams == resolvedParams
    }

    fun cancelApproval(approvalId: String) {
        approvedSnapshots.remove(approvalId)
    }
}
