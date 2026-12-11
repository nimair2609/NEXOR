package com.example.engine.task

import com.example.data.local.dao.TaskHistoryDao
import com.example.data.local.entity.TaskHistoryEntity
import com.example.data.local.entity.TaskStepAuditEntity
import com.example.security.NexorCryptoManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class TaskHistoryRecord(
    val id: Long,
    val planId: String,
    val requestSummary: String,
    val detectedLanguage: String,
    val executionState: String,
    val overallSuccess: Boolean,
    val summaryMessage: String,
    val stepCount: Int,
    val createdAtMs: Long,
    val completedAtMs: Long
)

data class TaskStepAuditRecord(
    val id: Long,
    val planId: String,
    val stepId: String,
    val capabilityId: String,
    val title: String,
    val verificationStatus: String,
    val message: String,
    val evidence: String,
    val attempts: Int,
    val durationMs: Long,
    val timestampMs: Long
)

/**
 * Encrypted Room-backed persistence for [TaskPlan] executions and per-step verification logs.
 */
class TaskHistoryRepository(
    private val taskHistoryDao: TaskHistoryDao,
    private val cryptoManager: NexorCryptoManager
) {
    val recentTasksFlow: Flow<List<TaskHistoryRecord>> =
        taskHistoryDao.getRecentTasksFlow(50).map { rows ->
            rows.map { row ->
                TaskHistoryRecord(
                    id = row.id,
                    planId = row.planId,
                    requestSummary = cryptoManager.decrypt(row.requestText),
                    detectedLanguage = row.detectedLanguage,
                    executionState = row.executionState,
                    overallSuccess = row.overallSuccess,
                    summaryMessage = cryptoManager.decrypt(row.summaryMessage),
                    stepCount = row.stepCount,
                    createdAtMs = row.createdAtMs,
                    completedAtMs = row.completedAtMs
                )
            }
        }

    val recentStepAuditsFlow: Flow<List<TaskStepAuditRecord>> =
        taskHistoryDao.getRecentStepAuditsFlow(100).map { rows ->
            rows.map { row ->
                TaskStepAuditRecord(
                    id = row.id,
                    planId = row.planId,
                    stepId = row.stepId,
                    capabilityId = row.capabilityId,
                    title = row.title,
                    verificationStatus = row.verificationStatus,
                    message = cryptoManager.decrypt(row.message),
                    evidence = row.evidence,
                    attempts = row.attempts,
                    durationMs = row.durationMs,
                    timestampMs = row.timestampMs
                )
            }
        }

    suspend fun recordTaskResult(plan: TaskPlan, result: TaskResult) {
        taskHistoryDao.insertTask(
            TaskHistoryEntity(
                planId = plan.planId,
                requestText = cryptoManager.encrypt(plan.originalRequest),
                detectedLanguage = plan.detectedLanguage,
                executionState = result.executionState.name,
                overallSuccess = result.overallSuccess,
                summaryMessage = cryptoManager.encrypt(result.summaryMessage),
                stepCount = result.stepResults.size,
                createdAtMs = plan.createdAtMs,
                completedAtMs = result.completedAtMs
            )
        )
        result.stepResults.forEach { step ->
            taskHistoryDao.insertStepAudit(
                TaskStepAuditEntity(
                    planId = plan.planId,
                    stepId = step.stepId,
                    capabilityId = step.capabilityId,
                    title = step.title,
                    verificationStatus = step.status.name,
                    message = cryptoManager.encrypt(step.message),
                    evidence = step.evidence,
                    attempts = step.attempts,
                    durationMs = step.durationMs,
                    timestampMs = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun getRecentTasksSnapshot(limit: Int = 25): List<TaskHistoryRecord> =
        taskHistoryDao.getRecentTasks(limit).map { row ->
            TaskHistoryRecord(
                id = row.id,
                planId = row.planId,
                requestSummary = cryptoManager.decrypt(row.requestText),
                detectedLanguage = row.detectedLanguage,
                executionState = row.executionState,
                overallSuccess = row.overallSuccess,
                summaryMessage = cryptoManager.decrypt(row.summaryMessage),
                stepCount = row.stepCount,
                createdAtMs = row.createdAtMs,
                completedAtMs = row.completedAtMs
            )
        }

    suspend fun getStepAuditsForPlan(planId: String): List<TaskStepAuditRecord> =
        taskHistoryDao.getStepAuditsForPlan(planId).map { row ->
            TaskStepAuditRecord(
                id = row.id,
                planId = row.planId,
                stepId = row.stepId,
                capabilityId = row.capabilityId,
                title = row.title,
                verificationStatus = row.verificationStatus,
                message = cryptoManager.decrypt(row.message),
                evidence = row.evidence,
                attempts = row.attempts,
                durationMs = row.durationMs,
                timestampMs = row.timestampMs
            )
        }

    suspend fun clearAll() {
        taskHistoryDao.clearAllStepAudits()
        taskHistoryDao.clearAllTasks()
    }
}
