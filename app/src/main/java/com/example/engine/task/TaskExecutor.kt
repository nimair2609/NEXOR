package com.example.engine.task

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Executes multi-step [TaskPlan] graphs with sequential dependencies, conditional steps,
 * bounded retries (only when safe), timeouts, approval pausing, cancellation, and independent verification.
 */
class TaskExecutor(
    private val androidContext: android.content.Context,
    private val registry: CapabilityRegistry,
    private val approvalEngine: ApprovalEngine,
    private val historyRepository: TaskHistoryRepository? = null
) {
    private val _progress = MutableStateFlow<TaskProgress?>(null)
    val progress: StateFlow<TaskProgress?> = _progress.asStateFlow()

    private var activeContext: TaskExecutionContext? = null
    private var pausedPlan: TaskPlan? = null
    private var pausedStepIndex: Int = 0
    private var pausedResults: MutableList<StepResult> = mutableListOf()
    private var pausedApproval: PendingStepApproval? = null

    val pendingApprovalFlow: Flow<PendingStepApproval?>
        get() = _pendingApproval
    private val _pendingApproval = MutableStateFlow<PendingStepApproval?>(null)

    fun cancelActiveTask(): Boolean {
        val ctx = activeContext ?: return false
        ctx.cancel()
        pausedApproval?.let { approvalEngine.cancelApproval(it.approvalId) }
        pausedApproval = null
        _pendingApproval.value = null
        pausedPlan = null
        pausedResults.clear()
        _progress.value = _progress.value?.copy(
            state = TaskExecutionState.CANCELLED,
            statusMessage = "Task cancelled, Boss.",
            pendingApproval = null
        )
        return true
    }

    fun markActiveTaskInterrupted(): Boolean {
        val ctx = activeContext ?: return false
        ctx.markInterrupted()
        _progress.value = _progress.value?.copy(
            state = TaskExecutionState.INTERRUPTED,
            statusMessage = "Task paused due to interruption; ready to resume."
        )
        return true
    }

    suspend fun executePlan(
        plan: TaskPlan,
        execContext: TaskExecutionContext = TaskExecutionContext(plan.planId, plan.originalRequest)
    ): TaskResult {
        if (plan.clarification != null) {
            return TaskResult(
                planId = plan.planId,
                originalRequest = plan.originalRequest,
                executionState = TaskExecutionState.AWAITING_CLARIFICATION,
                overallSuccess = false,
                summaryMessage = plan.clarification.question,
                stepResults = emptyList(),
                clarification = plan.clarification
            )
        }

        if (plan.steps.isEmpty()) {
            return TaskResult(
                planId = plan.planId,
                originalRequest = plan.originalRequest,
                executionState = TaskExecutionState.FAILED,
                overallSuccess = false,
                summaryMessage = "No executable actions were generated for that request.",
                stepResults = emptyList()
            )
        }

        activeContext = execContext
        pausedPlan = null
        pausedStepIndex = 0
        pausedResults = mutableListOf()
        pausedApproval = null
        _pendingApproval.value = null

        return runFromStep(plan, startIndex = 0, priorResults = mutableListOf(), execContext = execContext)
    }

    /**
     * Resumes a paused [TaskPlan] after the user approves or declines the active [PendingStepApproval].
     */
    suspend fun resolvePendingApproval(approved: Boolean): TaskResult? {
        val plan = pausedPlan ?: return null
        val ctx = activeContext ?: return null
        val pending = pausedApproval ?: return null

        pausedApproval = null
        _pendingApproval.value = null

        if (!approved) {
            approvalEngine.cancelApproval(pending.approvalId)
            val cancelledStep = StepResult(
                stepId = pending.stepId,
                capabilityId = pending.capabilityId,
                title = pending.title,
                status = TaskVerificationStatus.CANCELLED,
                message = "Action cancelled by user before execution."
            )
            pausedResults.add(cancelledStep)
            val finalResult = TaskResult(
                planId = plan.planId,
                originalRequest = plan.originalRequest,
                executionState = TaskExecutionState.CANCELLED,
                overallSuccess = false,
                summaryMessage = "Cancelled ${pending.title}, Boss.",
                stepResults = pausedResults.toList()
            )
            historyRepository?.recordTaskResult(plan, finalResult)
            clearActiveSession()
            return finalResult
        }

        val step = plan.steps.getOrNull(pausedStepIndex) ?: return null
        val resolvedParams = ctx.resolveParameters(step.inputParams)
        if (!approvalEngine.consumeApproval(pending.approvalId, resolvedParams)) {
            val blockedStep = StepResult(
                stepId = step.stepId,
                capabilityId = step.capabilityId,
                title = step.title,
                status = TaskVerificationStatus.BLOCKED_POLICY,
                message = "Approval rejected: parameters changed after user preview."
            )
            pausedResults.add(blockedStep)
            val finalResult = TaskResult(
                planId = plan.planId,
                originalRequest = plan.originalRequest,
                executionState = TaskExecutionState.FAILED,
                overallSuccess = false,
                summaryMessage = blockedStep.message,
                stepResults = pausedResults.toList()
            )
            historyRepository?.recordTaskResult(plan, finalResult)
            clearActiveSession()
            return finalResult
        }

        val stepResult = executeVerifiedStep(step, resolvedParams, ctx)
        pausedResults.add(stepResult)
        if (!stepResult.isSuccessLike) {
            val finalResult = finalizeResult(plan, pausedResults, ctx)
            historyRepository?.recordTaskResult(plan, finalResult)
            clearActiveSession()
            return finalResult
        }
        return runFromStep(
            plan = plan,
            startIndex = pausedStepIndex + 1,
            priorResults = pausedResults,
            execContext = ctx
        )
    }

    private suspend fun runFromStep(
        plan: TaskPlan,
        startIndex: Int,
        priorResults: MutableList<StepResult>,
        execContext: TaskExecutionContext
    ): TaskResult {
        val total = plan.steps.size
        for (index in startIndex until total) {
            if (execContext.isCancelled) {
                val cancelled = finalizeResult(plan, priorResults, execContext)
                historyRepository?.recordTaskResult(plan, cancelled)
                clearActiveSession()
                return cancelled
            }

            val step = plan.steps[index]
            val stepResultMap = priorResults.associateBy { it.stepId }

            // Check dependency satisfaction
            val failedDep = step.dependsOn.firstOrNull { depId ->
                val depRes = stepResultMap[depId]
                depRes == null || !depRes.isSuccessLike
            }
            if (failedDep != null) {
                priorResults.add(
                    StepResult(
                        stepId = step.stepId,
                        capabilityId = step.capabilityId,
                        title = step.title,
                        status = TaskVerificationStatus.CANCELLED,
                        message = "Skipped because prerequisite step '$failedDep' did not complete."
                    )
                )
                continue
            }

            // Evaluate conditional execution
            if (!isConditionMet(step.condition, execContext)) {
                priorResults.add(
                    StepResult(
                        stepId = step.stepId,
                        capabilityId = step.capabilityId,
                        title = step.title,
                        status = TaskVerificationStatus.CANCELLED,
                        message = "Condition not met; step skipped."
                    )
                )
                continue
            }

            val descriptor = registry.get(step.capabilityId)
            if (descriptor == null) {
                priorResults.add(
                    StepResult(
                        stepId = step.stepId,
                        capabilityId = step.capabilityId,
                        title = step.title,
                        status = TaskVerificationStatus.VERIFIED_FAILED,
                        message = "Capability '${step.capabilityId}' is not registered."
                    )
                )
                break
            }

            val resolvedParams = execContext.resolveParameters(step.inputParams)

            _progress.value = TaskProgress(
                planId = plan.planId,
                state = TaskExecutionState.RUNNING,
                currentStepIndex = index + 1,
                totalSteps = total,
                currentStepTitle = step.title,
                statusMessage = "Running step ${index + 1} of $total: ${step.title}"
            )

            // Approval check
            when (val approval = approvalEngine.evaluateStep(step, descriptor, resolvedParams)) {
                is ApprovalRequirement.BlockedBySecurityPolicy -> {
                    priorResults.add(
                        StepResult(
                            stepId = step.stepId,
                            capabilityId = step.capabilityId,
                            title = step.title,
                            status = TaskVerificationStatus.BLOCKED_POLICY,
                            message = approval.reason
                        )
                    )
                    break
                }
                is ApprovalRequirement.RequiresConfirmation -> {
                    val targetPreview = resolvedParams["contact"]
                        ?: resolvedParams["recipient"]
                        ?: resolvedParams["title"]
                        ?: resolvedParams["appName"]
                        ?: step.title
                    val contentPreview = resolvedParams["message"]
                        ?: resolvedParams["number"]
                        ?: resolvedParams.entries.joinToString(", ") { "${it.key}: ${it.value}" }
                    val pending = approvalEngine.registerPendingApproval(
                        PendingStepApproval(
                            planId = plan.planId,
                            stepId = step.stepId,
                            capabilityId = step.capabilityId,
                            title = step.title,
                            riskLevel = step.riskOverride ?: descriptor.riskLevel,
                            targetLabel = targetPreview,
                            contentPreview = contentPreview.ifBlank { step.title },
                            consequences = approval.reason,
                            frozenParams = resolvedParams
                        )
                    )
                    pausedPlan = plan
                    pausedStepIndex = index
                    pausedResults = priorResults
                    pausedApproval = pending
                    _pendingApproval.value = pending
                    _progress.value = TaskProgress(
                        planId = plan.planId,
                        state = TaskExecutionState.AWAITING_APPROVAL,
                        currentStepIndex = index + 1,
                        totalSteps = total,
                        currentStepTitle = step.title,
                        statusMessage = "Waiting for Boss's confirmation: ${step.title}",
                        pendingApproval = pending
                    )
                    return TaskResult(
                        planId = plan.planId,
                        originalRequest = plan.originalRequest,
                        executionState = TaskExecutionState.AWAITING_APPROVAL,
                        overallSuccess = false,
                        summaryMessage = "${pending.title} — ${pending.consequences}",
                        stepResults = priorResults.toList(),
                        pendingApproval = pending
                    )
                }
                ApprovalRequirement.AutoApproved -> Unit
            }

            val result = executeVerifiedStep(step, resolvedParams, execContext)
            priorResults.add(result)

            if (!result.isSuccessLike && result.status != TaskVerificationStatus.BLOCKED_PERMISSION) {
                // Stop dependent chain cleanly unless remaining steps are independent
                val hasDependentStepsAhead = plan.steps.drop(index + 1).any { step.stepId in it.dependsOn }
                if (hasDependentStepsAhead) {
                    continue
                }
            }
        }

        val finalResult = finalizeResult(plan, priorResults, execContext)
        historyRepository?.recordTaskResult(plan, finalResult)
        clearActiveSession()
        return finalResult
    }

    private suspend fun executeVerifiedStep(
        step: TaskStep,
        resolvedParams: Map<String, String>,
        execContext: TaskExecutionContext
    ): StepResult {
        val startMs = System.currentTimeMillis()
        val primary = registry.get(step.capabilityId)
            ?: return StepResult(
                stepId = step.stepId,
                capabilityId = step.capabilityId,
                title = step.title,
                status = TaskVerificationStatus.VERIFIED_FAILED,
                message = "Capability '${step.capabilityId}' unavailable."
            )

        val availability = primary.evaluateAvailability(androidContext)
        if (availability == CapabilityAvailability.NEEDS_PERMISSION ||
            availability == CapabilityAvailability.NEEDS_SPECIAL_ACCESS
        ) {
            // Try fallback capability if one exists and is available
            val fbId = step.fallbackCapabilityId ?: primary.fallbackCapabilityId
            val fbDesc = fbId?.let { registry.get(it) }
            if (fbDesc != null && fbDesc.evaluateAvailability(androidContext) == CapabilityAvailability.AVAILABLE) {
                return runSingleDescriptor(step, fbDesc, resolvedParams, execContext, startMs, usedFallback = fbDesc.id)
            }
            val missingPerm = primary.requiredPermissions.firstOrNull() ?: primary.requiresSpecialAccess
            return StepResult(
                stepId = step.stepId,
                capabilityId = step.capabilityId,
                title = step.title,
                status = TaskVerificationStatus.BLOCKED_PERMISSION,
                message = "Missing permission or access (${missingPerm ?: "required permission"}) to ${step.title.lowercase()}.",
                durationMs = System.currentTimeMillis() - startMs
            )
        }

        if (availability == CapabilityAvailability.UNSUPPORTED_OS_VERSION ||
            availability == CapabilityAvailability.UNAVAILABLE_ON_DEVICE
        ) {
            val fbId = step.fallbackCapabilityId ?: primary.fallbackCapabilityId
            val fbDesc = fbId?.let { registry.get(it) }
            if (fbDesc != null && fbDesc.evaluateAvailability(androidContext) == CapabilityAvailability.AVAILABLE) {
                return runSingleDescriptor(step, fbDesc, resolvedParams, execContext, startMs, usedFallback = fbDesc.id)
            }
            return StepResult(
                stepId = step.stepId,
                capabilityId = step.capabilityId,
                title = step.title,
                status = TaskVerificationStatus.VERIFIED_FAILED,
                message = "${step.title} is not supported on this Android device.",
                durationMs = System.currentTimeMillis() - startMs
            )
        }

        return runSingleDescriptor(step, primary, resolvedParams, execContext, startMs, usedFallback = null)
    }

    private suspend fun runSingleDescriptor(
        step: TaskStep,
        descriptor: CapabilityDescriptor,
        resolvedParams: Map<String, String>,
        execContext: TaskExecutionContext,
        startMs: Long,
        usedFallback: String?
    ): StepResult {
        // Guardrail: never repeat an externally visible action automatically unless verified not sent/placed.
        val allowedAttempts = if (step.isExternallyVisibleSideEffect || descriptor.isExternallyVisibleSideEffect) {
            1
        } else {
            step.maxRetries.coerceIn(1, 3)
        }

        var lastOutput: AdapterExecutionOutput? = null
        var lastVerification: VerificationOutcome? = null
        var attemptsDone = 0

        for (attempt in 1..allowedAttempts) {
            attemptsDone = attempt
            if (execContext.isCancelled) {
                return StepResult(
                    stepId = step.stepId,
                    capabilityId = descriptor.id,
                    title = step.title,
                    status = TaskVerificationStatus.CANCELLED,
                    message = "Cancelled during execution.",
                    attempts = attemptsDone,
                    durationMs = System.currentTimeMillis() - startMs
                )
            }

            val output = withTimeoutOrNull(step.timeoutMs.coerceAtLeast(1_500L)) {
                descriptor.adapter.execute(descriptor.id, resolvedParams, execContext)
            } ?: AdapterExecutionOutput(
                dispatched = false,
                message = "${step.title} timed out after ${step.timeoutMs / 1000L}s."
            )
            lastOutput = output

            if (output.missingPermission != null) {
                return StepResult(
                    stepId = step.stepId,
                    capabilityId = descriptor.id,
                    title = step.title,
                    status = TaskVerificationStatus.BLOCKED_PERMISSION,
                    message = output.message,
                    attempts = attemptsDone,
                    durationMs = System.currentTimeMillis() - startMs,
                    usedFallbackCapabilityId = usedFallback
                )
            }
            if (output.policyBlockedReason != null) {
                return StepResult(
                    stepId = step.stepId,
                    capabilityId = descriptor.id,
                    title = step.title,
                    status = TaskVerificationStatus.BLOCKED_POLICY,
                    message = output.policyBlockedReason,
                    attempts = attemptsDone,
                    durationMs = System.currentTimeMillis() - startMs,
                    usedFallbackCapabilityId = usedFallback
                )
            }

            val verification = descriptor.adapter.verify(descriptor.id, resolvedParams, output, execContext)
            lastVerification = verification

            val succeeded = verification.status == TaskVerificationStatus.VERIFIED_SUCCESS ||
                verification.status == TaskVerificationStatus.LAUNCHED_MANUAL_HANDOFF ||
                verification.status == TaskVerificationStatus.UNVERIFIED

            if (succeeded) {
                execContext.recordStepOutput(step.stepId, output.outputData)
                return StepResult(
                    stepId = step.stepId,
                    capabilityId = descriptor.id,
                    title = step.title,
                    status = verification.status,
                    message = verification.userFacingSummary ?: output.message,
                    evidence = verification.evidence,
                    outputData = output.outputData,
                    attempts = attemptsDone,
                    durationMs = System.currentTimeMillis() - startMs,
                    usedFallbackCapabilityId = usedFallback
                )
            }
        }

        // Try registered fallback capability on primary failure if safe
        val fbId = if (usedFallback == null) (step.fallbackCapabilityId ?: descriptor.fallbackCapabilityId) else null
        val fbDesc = fbId?.let { registry.get(it) }
        if (fbDesc != null &&
            !descriptor.isExternallyVisibleSideEffect &&
            fbDesc.evaluateAvailability(androidContext) == CapabilityAvailability.AVAILABLE
        ) {
            return runSingleDescriptor(step, fbDesc, resolvedParams, execContext, startMs, usedFallback = fbDesc.id)
        }

        return StepResult(
            stepId = step.stepId,
            capabilityId = descriptor.id,
            title = step.title,
            status = lastVerification?.status ?: TaskVerificationStatus.VERIFIED_FAILED,
            message = lastVerification?.userFacingSummary ?: lastOutput?.message ?: "${step.title} failed.",
            evidence = lastVerification?.evidence.orEmpty(),
            outputData = lastOutput?.outputData.orEmpty(),
            attempts = attemptsDone,
            durationMs = System.currentTimeMillis() - startMs,
            usedFallbackCapabilityId = usedFallback
        )
    }

    private fun isConditionMet(condition: StepCondition?, ctx: TaskExecutionContext): Boolean {
        if (condition == null) return true
        val actual = ctx.getOutputValue(condition.sourceStepId, condition.outputKey)
        if (condition.requireNonBlank && actual.isNullOrBlank()) return false
        if (condition.equalsValue != null && !actual.equals(condition.equalsValue, ignoreCase = true)) return false
        return true
    }

    private fun finalizeResult(
        plan: TaskPlan,
        results: List<StepResult>,
        execContext: TaskExecutionContext
    ): TaskResult {
        val state = when {
            execContext.isCancelled -> TaskExecutionState.CANCELLED
            results.isEmpty() -> TaskExecutionState.FAILED
            results.all { it.isSuccessLike } -> TaskExecutionState.COMPLETED
            results.any { it.isSuccessLike } -> TaskExecutionState.PARTIAL_SUCCESS
            else -> TaskExecutionState.FAILED
        }
        val overallSuccess = state == TaskExecutionState.COMPLETED
        val summary = when {
            results.size == 1 -> results.first().message
            state == TaskExecutionState.COMPLETED ->
                "Done, Boss. " + results.joinToString(" ") { it.message }
            state == TaskExecutionState.PARTIAL_SUCCESS ->
                "Partially completed, Boss. " + results.joinToString(" ") { "${it.title}: ${it.message}" }
            else -> results.lastOrNull()?.message ?: "Task could not be completed."
        }
        return TaskResult(
            planId = plan.planId,
            originalRequest = plan.originalRequest,
            executionState = state,
            overallSuccess = overallSuccess,
            summaryMessage = summary,
            stepResults = results.toList()
        )
    }

    private fun clearActiveSession() {
        activeContext = null
        pausedPlan = null
        pausedStepIndex = 0
        pausedResults.clear()
        pausedApproval = null
        _pendingApproval.value = null
        _progress.value = null
    }
}
