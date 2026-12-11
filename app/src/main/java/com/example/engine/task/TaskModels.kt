package com.example.engine.task

import java.util.UUID

/**
 * Risk tier enforced by [TaskApprovalPolicy] and [ApprovalEngine].
 */
enum class TaskRiskLevel {
    LOW,     // Opening apps, web search, volume adjustments, ordinary navigation
    MEDIUM,  // Calendar changes, modifying settings, reading private content
    HIGH     // Sending messages, placing/answering calls, sharing files, deleting data, purchases
}

/**
 * Truthful result of independent post-execution verification.
 * Never equates intent dispatch with confirmed end-to-end completion.
 */
enum class TaskVerificationStatus {
    VERIFIED_SUCCESS,        // Independently confirmed via Android OS / local store state
    LAUNCHED_MANUAL_HANDOFF, // Opened target app/panel/composer; user finishes or confirms on screen
    UNVERIFIED,              // Action dispatched where Android exposes no read-back state
    VERIFIED_FAILED,         // State check confirmed the action did not take effect
    BLOCKED_PERMISSION,      // Missing Android runtime permission or special access
    BLOCKED_POLICY,          // Blocked by security / Play / approval policy (e.g., emergency or protected UI)
    CANCELLED,               // User declined approval or cancelled execution
    NEEDS_CLARIFICATION      // Required entity/slot ambiguous or missing
}

enum class TaskExecutionState {
    PLANNED,
    AWAITING_CLARIFICATION,
    AWAITING_APPROVAL,
    RUNNING,
    INTERRUPTED,
    COMPLETED,
    PARTIAL_SUCCESS,
    FAILED,
    CANCELLED
}

/**
 * Optional condition controlling whether a [TaskStep] runs based on prior step output.
 */
data class StepCondition(
    val sourceStepId: String,
    val outputKey: String,
    val equalsValue: String? = null,
    val requireNonBlank: Boolean = false
)

/**
 * Clarifying prompt raised when an utterance lacks a required target or has multiple matches.
 */
data class TaskClarificationRequest(
    val question: String,
    val slotName: String,
    val options: List<String> = emptyList(),
    val targetStepId: String? = null
)

/**
 * Declarative unit of work inside a [TaskPlan].
 */
data class TaskStep(
    val stepId: String = "step_${UUID.randomUUID().toString().take(8)}",
    val capabilityId: String,
    val title: String,
    val inputParams: Map<String, String> = emptyMap(),
    val dependsOn: List<String> = emptyList(),
    val condition: StepCondition? = null,
    val maxRetries: Int = 1,
    val timeoutMs: Long = 12_000L,
    val fallbackCapabilityId: String? = null,
    val riskOverride: TaskRiskLevel? = null,
    val isExternallyVisibleSideEffect: Boolean = false
)

/**
 * Multi-step plan produced by the IntentPlannerEngine in English, Hindi, or Hinglish.
 */
data class TaskPlan(
    val planId: String = "plan_${UUID.randomUUID().toString().take(10)}",
    val originalRequest: String,
    val detectedLanguage: String = "AUTO",
    val summary: String = "",
    val steps: List<TaskStep>,
    val clarification: TaskClarificationRequest? = null,
    val createdAtMs: Long = System.currentTimeMillis()
)

/**
 * Live mutable context threaded across dependent steps inside a single [TaskPlan].
 */
class TaskExecutionContext(
    val planId: String,
    val originalRequest: String,
    val allowCloudProcessing: Boolean = false,
    val preferredLanguage: String = "AUTO"
) {
    private val outputs = linkedMapOf<String, Map<String, String>>()
    private val sharedEntities = linkedMapOf<String, String>()

    @Volatile
    var isCancelled: Boolean = false
        private set

    @Volatile
    var isInterrupted: Boolean = false
        private set

    fun cancel() {
        isCancelled = true
    }

    fun markInterrupted() {
        isInterrupted = true
    }

    fun recordStepOutput(stepId: String, data: Map<String, String>) {
        if (data.isNotEmpty()) {
            outputs[stepId] = data
        }
    }

    fun getStepOutput(stepId: String): Map<String, String> = outputs[stepId].orEmpty()

    fun getOutputValue(stepId: String, key: String): String? = outputs[stepId]?.get(key)

    fun putEntity(key: String, value: String) {
        if (value.isNotBlank()) {
            sharedEntities[key] = value
        }
    }

    fun getEntity(key: String): String? = sharedEntities[key]

    fun allOutputsSnapshot(): Map<String, Map<String, String>> = outputs.toMap()

    /**
     * Resolves `${stepId.key}` and `${entity.key}` placeholders from prior step results.
     */
    fun resolveParameters(rawParams: Map<String, String>): Map<String, String> {
        val pattern = Regex("\\$\\{([a-zA-Z0-9_]+)\\.([a-zA-Z0-9_]+)}")
        return rawParams.mapValues { (_, rawValue) ->
            pattern.replace(rawValue) { match ->
                val scope = match.groupValues[1]
                val key = match.groupValues[2]
                if (scope == "entity") {
                    sharedEntities[key] ?: ""
                } else {
                    outputs[scope]?.get(key) ?: ""
                }
            }
        }
    }
}

/**
 * Low-level execution output returned by an [ExecutionAdapter] before verification.
 */
data class AdapterExecutionOutput(
    val dispatched: Boolean,
    val message: String,
    val outputData: Map<String, String> = emptyMap(),
    val isManualHandoff: Boolean = false,
    val missingPermission: String? = null,
    val policyBlockedReason: String? = null,
    val alreadyVerifiedStatus: TaskVerificationStatus? = null
)

/**
 * Independent verification assessment produced after execution.
 */
data class VerificationOutcome(
    val status: TaskVerificationStatus,
    val evidence: String,
    val userFacingSummary: String? = null
)

/**
 * Outcome for a single [TaskStep].
 */
data class StepResult(
    val stepId: String,
    val capabilityId: String,
    val title: String,
    val status: TaskVerificationStatus,
    val message: String,
    val evidence: String = "",
    val outputData: Map<String, String> = emptyMap(),
    val attempts: Int = 1,
    val durationMs: Long = 0L,
    val usedFallbackCapabilityId: String? = null
) {
    val isSuccessLike: Boolean
        get() = status == TaskVerificationStatus.VERIFIED_SUCCESS ||
            status == TaskVerificationStatus.LAUNCHED_MANUAL_HANDOFF ||
            status == TaskVerificationStatus.UNVERIFIED
}

/**
 * Final outcome of executing a [TaskPlan].
 */
data class TaskResult(
    val planId: String,
    val originalRequest: String,
    val executionState: TaskExecutionState,
    val overallSuccess: Boolean,
    val summaryMessage: String,
    val stepResults: List<StepResult>,
    val clarification: TaskClarificationRequest? = null,
    val pendingApproval: PendingStepApproval? = null,
    val completedAtMs: Long = System.currentTimeMillis()
)

/**
 * Emitted to UI/Voice coordinator while a multi-step task is executing or paused.
 */
data class TaskProgress(
    val planId: String,
    val state: TaskExecutionState,
    val currentStepIndex: Int,
    val totalSteps: Int,
    val currentStepTitle: String,
    val statusMessage: String,
    val pendingApproval: PendingStepApproval? = null
)

/**
 * Snapshot representing an awaiting approval gate with frozen parameters.
 */
data class PendingStepApproval(
    val approvalId: String = "apr_${UUID.randomUUID().toString().take(8)}",
    val planId: String,
    val stepId: String,
    val capabilityId: String,
    val title: String,
    val riskLevel: TaskRiskLevel,
    val targetLabel: String,
    val contentPreview: String,
    val consequences: String,
    val frozenParams: Map<String, String>,
    val createdAtMs: Long = System.currentTimeMillis()
)
