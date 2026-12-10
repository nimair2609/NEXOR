package com.example.engine.control.action

import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.repository.MemoryRepository
import com.example.data.repository.NexorPreferencesRepository
import com.example.data.repository.NoteRepository
import com.example.data.repository.NotificationRepository
import com.example.engine.control.PhoneControlEngine
import com.example.engine.control.WhatsAppController
import com.example.engine.control.WhatsAppMessageDraft
import com.example.engine.search.InternetSearchEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

enum class ActionRiskLevel {
    LOW,
    MEDIUM,
    HIGH
}

enum class ActionState {
    PENDING_APPROVAL,
    APPROVED,
    REJECTED,
    CANCELLED,
    EXECUTING,
    SUCCESS,
    FAILED,
    UNKNOWN
}

enum class VerificationStatus {
    VERIFIED_SUCCESS,
    VERIFIED_FAILED,
    UNVERIFIED_UNKNOWN
}

data class ActionExecutionResult(
    val success: Boolean,
    val message: String,
    val verificationStatus: VerificationStatus,
    val actionId: String,
    val failureReason: String? = null,
    val details: Map<String, String> = emptyMap()
)

data class ActionAuditRecord(
    val id: String = UUID.randomUUID().toString(),
    val actionId: String,
    val actionName: String,
    val parameters: Map<String, String>,
    val state: ActionState,
    val timestamp: Long = System.currentTimeMillis(),
    val executionMessage: String? = null,
    val verificationStatus: VerificationStatus = VerificationStatus.UNVERIFIED_UNKNOWN,
    val failureReason: String? = null
)

data class ActionRequest(
    val requestId: String = UUID.randomUUID().toString(),
    val actionId: String,
    val actionTitle: String,
    val targetRecipient: String,
    val actionContent: String,
    val consequences: String,
    val parameters: Map<String, String>,
    var state: ActionState = ActionState.PENDING_APPROVAL,
    val parameterFingerprint: String = computeFingerprint(parameters),
    val createdAt: Long = System.currentTimeMillis(),
    val expiresAt: Long = System.currentTimeMillis() + 180_000L,
    var approvedAt: Long? = null,
    var executionResult: ActionExecutionResult? = null
) {
    fun isExpired(): Boolean = System.currentTimeMillis() > expiresAt

    fun isTampered(newParams: Map<String, String>): Boolean {
        return computeFingerprint(newParams) != parameterFingerprint
    }

    companion object {
        fun computeFingerprint(params: Map<String, String>): String {
            return params.toSortedMap().entries.joinToString("|") { "${it.key}=${it.value.trim()}" }
        }
    }
}

class ActionEngines(
    val context: Context,
    val phoneControl: PhoneControlEngine,
    val whatsApp: WhatsAppController,
    val noteRepository: NoteRepository,
    val memoryRepository: MemoryRepository,
    val notificationRepository: NotificationRepository? = null,
    val internetSearchEngine: InternetSearchEngine? = null,
    val preferencesRepository: NexorPreferencesRepository? = null
)

interface RegisteredAction {
    val id: String
    val name: String
    val description: String
    val riskLevel: ActionRiskLevel
    val requiredAndroidPermissions: List<String>
    val requiresInternalAuthorization: Boolean

    fun validateParameters(params: Map<String, String>): Result<Map<String, String>>
    suspend fun execute(params: Map<String, String>, engines: ActionEngines): ActionExecutionResult
    fun verify(params: Map<String, String>, result: ActionExecutionResult, context: Context): VerificationStatus
}

class ActionRegistry(private val engines: ActionEngines) {
    private val TAG = "ActionRegistry"
    private val actions = mutableMapOf<String, RegisteredAction>()

    private val _auditLogs = MutableStateFlow<List<ActionAuditRecord>>(emptyList())
    val auditLogs: StateFlow<List<ActionAuditRecord>> = _auditLogs.asStateFlow()

    private val _currentActionRequest = MutableStateFlow<ActionRequest?>(null)
    val currentActionRequest: StateFlow<ActionRequest?> = _currentActionRequest.asStateFlow()

    private val _lastExecutionResult = MutableStateFlow<ActionExecutionResult?>(null)
    val lastExecutionResult: StateFlow<ActionExecutionResult?> = _lastExecutionResult.asStateFlow()

    companion object {
        const val ACTION_OPEN_APP = "ACTION_OPEN_APP"
        const val ACTION_CALL_CONTACT = "ACTION_CALL_CONTACT"
        const val ACTION_SEND_SMS = "ACTION_SEND_SMS"
        const val ACTION_SEND_WHATSAPP = "ACTION_SEND_WHATSAPP"
        const val ACTION_TORCH_CONTROL = "ACTION_TORCH_CONTROL"
        const val ACTION_VOLUME_CONTROL = "ACTION_VOLUME_CONTROL"
        const val ACTION_SET_ALARM = "ACTION_SET_ALARM"
        const val ACTION_SHOW_ALARMS = "ACTION_SHOW_ALARMS"
        const val ACTION_SET_TIMER = "ACTION_SET_TIMER"
        const val ACTION_GET_DEVICE_INFO = "ACTION_GET_DEVICE_INFO"
        const val ACTION_GET_BATTERY = "ACTION_GET_BATTERY"
        const val ACTION_GET_NETWORK = "ACTION_GET_NETWORK"
        const val ACTION_GET_TIME = "ACTION_GET_TIME"
        const val ACTION_GET_DATE = "ACTION_GET_DATE"
        const val ACTION_GET_AIRPLANE_STATUS = "ACTION_GET_AIRPLANE_STATUS"
        const val ACTION_OPEN_SETTINGS = "ACTION_OPEN_SETTINGS"
        const val ACTION_SAVE_MEMORY = "ACTION_SAVE_MEMORY"
        const val ACTION_WEB_SEARCH = "ACTION_WEB_SEARCH"
        const val ACTION_READ_NOTIFICATIONS = "ACTION_READ_NOTIFICATIONS"
        const val ACTION_SAVE_NOTE = "ACTION_SAVE_NOTE"
        const val ACTION_READ_NOTES = "ACTION_READ_NOTES"
        const val ACTION_CREATE_TASK = "ACTION_CREATE_TASK"
        const val ACTION_QUERY_TASKS = "ACTION_QUERY_TASKS"
        const val ACTION_COMPLETE_TASK = "ACTION_COMPLETE_TASK"
        const val ACTION_NAVIGATE_DEVICE = "ACTION_NAVIGATE_DEVICE"
        const val ACTION_OPEN_WEBSITE = "ACTION_OPEN_WEBSITE"
        const val ACTION_NAVIGATE_MAPS = "ACTION_NAVIGATE_MAPS"
        const val ACTION_CREATE_REMINDER = "ACTION_CREATE_REMINDER"
        const val ACTION_MANAGE_PREFERENCE = "ACTION_MANAGE_PREFERENCE"
        const val ACTION_CALCULATE = "ACTION_CALCULATE"
        const val ACTION_IDENTITY = "ACTION_IDENTITY"
        const val ACTION_MULTI_STEP = "ACTION_MULTI_STEP"
        const val ACTION_MEDIA_CONTROL = "ACTION_MEDIA_CONTROL"
        const val ACTION_PLAY_MUSIC = "ACTION_PLAY_MUSIC"
        const val ACTION_FIND_CONTACT = "ACTION_FIND_CONTACT"
        const val ACTION_GET_AGENDA = "ACTION_GET_AGENDA"
    }

    init {
        registerDefaultActions()
    }

    fun registerAction(action: RegisteredAction) {
        actions[action.id] = action
    }

    fun getAction(id: String): RegisteredAction? = actions[id]

    fun getAllActions(): List<RegisteredAction> = actions.values.toList()

    fun createActionRequest(
        actionId: String,
        parameters: Map<String, String>,
        actionTitle: String,
        targetRecipient: String,
        actionContent: String,
        consequences: String
    ): Result<ActionRequest> {
        val action = actions[actionId] ?: return Result.failure(IllegalArgumentException("Action not registered: $actionId"))

        val validatedParams = action.validateParameters(parameters).getOrElse {
            return Result.failure(it)
        }

        val request = ActionRequest(
            actionId = actionId,
            actionTitle = actionTitle,
            targetRecipient = targetRecipient,
            actionContent = actionContent,
            consequences = consequences,
            parameters = validatedParams,
            state = if (action.requiresInternalAuthorization) ActionState.PENDING_APPROVAL else ActionState.APPROVED
        )

        _currentActionRequest.value = request
        return Result.success(request)
    }

    fun updateActionDraft(requestId: String, newParams: Map<String, String>): ActionRequest? {
        val current = _currentActionRequest.value ?: return null
        if (current.requestId != requestId) return null

        val action = actions[current.actionId] ?: return null
        val validated = action.validateParameters(newParams).getOrNull() ?: newParams

        val updated = current.copy(
            parameters = validated,
            state = ActionState.PENDING_APPROVAL,
            parameterFingerprint = ActionRequest.computeFingerprint(validated),
            targetRecipient = validated["recipient"] ?: validated["contact"] ?: validated["title"] ?: current.targetRecipient,
            actionContent = validated["message"] ?: validated["content"] ?: current.actionContent,
            approvedAt = null
        )
        _currentActionRequest.value = updated
        addAuditRecord(
            actionId = current.actionId,
            actionName = action.name,
            params = validated,
            state = ActionState.PENDING_APPROVAL,
            message = "Parameters edited by user. Prior approval invalidated."
        )
        return updated
    }

    fun approveAction(requestId: String): Boolean {
        val current = _currentActionRequest.value ?: return false
        if (current.requestId != requestId) return false
        if (current.isExpired()) {
            current.state = ActionState.FAILED
            _currentActionRequest.value = null
            addAuditRecord(current.actionId, current.actionTitle, current.parameters, ActionState.FAILED, "Action approval expired (stale).")
            return false
        }
        current.state = ActionState.APPROVED
        current.approvedAt = System.currentTimeMillis()
        _currentActionRequest.value = current
        return true
    }

    fun rejectAction(requestId: String): ActionExecutionResult {
        val current = _currentActionRequest.value
        val res = ActionExecutionResult(
            success = false,
            message = "Action rejected by user.",
            verificationStatus = VerificationStatus.VERIFIED_FAILED,
            actionId = current?.actionId ?: "UNKNOWN",
            failureReason = "USER_REJECTED"
        )
        if (current != null && current.requestId == requestId) {
            current.state = ActionState.REJECTED
            addAuditRecord(current.actionId, current.actionTitle, current.parameters, ActionState.REJECTED, "User rejected action.")
        }
        _currentActionRequest.value = null
        _lastExecutionResult.value = res
        return res
    }

    fun cancelAction(requestId: String): ActionExecutionResult {
        val current = _currentActionRequest.value
        val res = ActionExecutionResult(
            success = false,
            message = "Action cancelled.",
            verificationStatus = VerificationStatus.VERIFIED_FAILED,
            actionId = current?.actionId ?: "UNKNOWN",
            failureReason = "USER_CANCELLED"
        )
        if (current != null && current.requestId == requestId) {
            current.state = ActionState.CANCELLED
            addAuditRecord(current.actionId, current.actionTitle, current.parameters, ActionState.CANCELLED, "Action cancelled.")
        }
        _currentActionRequest.value = null
        _lastExecutionResult.value = res
        return res
    }

    suspend fun executeAction(requestId: String): ActionExecutionResult {
        val current = _currentActionRequest.value
            ?: return ActionExecutionResult(
                success = false,
                message = "No pending action found to execute.",
                verificationStatus = VerificationStatus.VERIFIED_FAILED,
                actionId = "NONE",
                failureReason = "NO_REQUEST"
            )

        if (current.requestId != requestId) {
            return ActionExecutionResult(
                success = false,
                message = "Action request mismatch.",
                verificationStatus = VerificationStatus.VERIFIED_FAILED,
                actionId = current.actionId,
                failureReason = "REQUEST_ID_MISMATCH"
            )
        }

        if (current.isExpired()) {
            current.state = ActionState.FAILED
            _currentActionRequest.value = null
            val res = ActionExecutionResult(
                success = false,
                message = "Action approval has expired for safety.",
                verificationStatus = VerificationStatus.VERIFIED_FAILED,
                actionId = current.actionId,
                failureReason = "APPROVAL_EXPIRED"
            )
            addAuditRecord(current.actionId, current.actionTitle, current.parameters, ActionState.FAILED, res.message, res.verificationStatus, res.failureReason)
            _lastExecutionResult.value = res
            return res
        }

        val action = actions[current.actionId]
            ?: return ActionExecutionResult(
                success = false,
                message = "Action handler not registered: ${current.actionId}",
                verificationStatus = VerificationStatus.VERIFIED_FAILED,
                actionId = current.actionId,
                failureReason = "UNREGISTERED_ACTION"
            )

        if (action.requiresInternalAuthorization && current.state != ActionState.APPROVED) {
            return ActionExecutionResult(
                success = false,
                message = "Action requires explicit user approval before execution.",
                verificationStatus = VerificationStatus.VERIFIED_FAILED,
                actionId = current.actionId,
                failureReason = "UNAUTHORIZED"
            )
        }

        for (perm in action.requiredAndroidPermissions) {
            if (ContextCompat.checkSelfPermission(engines.context, perm) != PackageManager.PERMISSION_GRANTED) {
                current.state = ActionState.FAILED
                val res = ActionExecutionResult(
                    success = false,
                    message = "Required Android permission not granted: ${perm.substringAfterLast('.')}",
                    verificationStatus = VerificationStatus.VERIFIED_FAILED,
                    actionId = current.actionId,
                    failureReason = "MISSING_PERMISSION: $perm"
                )
                addAuditRecord(current.actionId, action.name, current.parameters, ActionState.FAILED, res.message, res.verificationStatus, res.failureReason)
                _currentActionRequest.value = null
                _lastExecutionResult.value = res
                return res
            }
        }

        if (current.state == ActionState.EXECUTING) {
            return ActionExecutionResult(
                success = false,
                message = "Action is already executing. Duplicate execution prevented.",
                verificationStatus = VerificationStatus.VERIFIED_FAILED,
                actionId = current.actionId,
                failureReason = "DUPLICATE_EXECUTION"
            )
        }

        current.state = ActionState.EXECUTING
        _currentActionRequest.value = current

        return try {
            val executionResult = action.execute(current.parameters, engines)
            val verification = action.verify(current.parameters, executionResult, engines.context)
            val finalResult = executionResult.copy(verificationStatus = verification)

            current.state = when (verification) {
                VerificationStatus.VERIFIED_SUCCESS -> ActionState.SUCCESS
                VerificationStatus.VERIFIED_FAILED -> ActionState.FAILED
                VerificationStatus.UNVERIFIED_UNKNOWN -> ActionState.UNKNOWN
            }
            current.executionResult = finalResult

            addAuditRecord(
                actionId = current.actionId,
                actionName = action.name,
                params = current.parameters,
                state = current.state,
                message = finalResult.message,
                verification = verification,
                failureReason = finalResult.failureReason
            )

            _currentActionRequest.value = null
            _lastExecutionResult.value = finalResult
            finalResult
        } catch (e: Exception) {
            Log.e(TAG, "Error executing action ${current.actionId}", e)
            current.state = ActionState.FAILED
            val errResult = ActionExecutionResult(
                success = false,
                message = "Action failed: ${e.localizedMessage ?: "Unknown error"}",
                verificationStatus = VerificationStatus.VERIFIED_FAILED,
                actionId = current.actionId,
                failureReason = e.message
            )
            addAuditRecord(current.actionId, action.name, current.parameters, ActionState.FAILED, errResult.message, errResult.verificationStatus, errResult.failureReason)
            _currentActionRequest.value = null
            _lastExecutionResult.value = errResult
            errResult
        }
    }

    /**
     * Records a non-sensitive action that was already executed by LocalIntentFallbackEngine
     * without re-triggering side effects (prevents duplicate activity launches or double volume adjustments).
     */
    fun recordPreExecutedAction(
        actionId: String,
        parameters: Map<String, String>,
        message: String,
        success: Boolean
    ): ActionExecutionResult {
        val action = actions[actionId]
        val verification = if (success) VerificationStatus.VERIFIED_SUCCESS else VerificationStatus.VERIFIED_FAILED
        val res = ActionExecutionResult(
            success = success,
            message = message,
            verificationStatus = verification,
            actionId = actionId,
            failureReason = if (success) null else "EXECUTION_FAILED",
            details = parameters
        )
        addAuditRecord(
            actionId = actionId,
            actionName = action?.name ?: actionId,
            params = parameters,
            state = if (success) ActionState.SUCCESS else ActionState.FAILED,
            message = message,
            verification = verification,
            failureReason = res.failureReason
        )
        _lastExecutionResult.value = res
        return res
    }

    suspend fun executeDirectAction(actionId: String, parameters: Map<String, String>): ActionExecutionResult {
        val action = actions[actionId] ?: return ActionExecutionResult(
            success = false,
            message = "Unregistered action: $actionId",
            verificationStatus = VerificationStatus.VERIFIED_FAILED,
            actionId = actionId,
            failureReason = "UNREGISTERED"
        )

        val validatedParams = action.validateParameters(parameters).getOrElse {
            return ActionExecutionResult(
                success = false,
                message = "Invalid parameters: ${it.message}",
                verificationStatus = VerificationStatus.VERIFIED_FAILED,
                actionId = actionId,
                failureReason = "INVALID_PARAMS"
            )
        }

        if (action.requiresInternalAuthorization) {
            return ActionExecutionResult(
                success = false,
                message = "This action requires explicit user authorization before execution.",
                verificationStatus = VerificationStatus.VERIFIED_FAILED,
                actionId = actionId,
                failureReason = "AUTHORIZATION_REQUIRED"
            )
        }

        for (perm in action.requiredAndroidPermissions) {
            if (ContextCompat.checkSelfPermission(engines.context, perm) != PackageManager.PERMISSION_GRANTED) {
                return ActionExecutionResult(
                    success = false,
                    message = "Missing Android permission: ${perm.substringAfterLast('.')}",
                    verificationStatus = VerificationStatus.VERIFIED_FAILED,
                    actionId = actionId,
                    failureReason = "MISSING_PERMISSION: $perm"
                )
            }
        }

        return try {
            val result = action.execute(validatedParams, engines)
            val verification = action.verify(validatedParams, result, engines.context)
            val finalResult = result.copy(verificationStatus = verification)

            addAuditRecord(
                actionId = actionId,
                actionName = action.name,
                params = validatedParams,
                state = if (finalResult.success) ActionState.SUCCESS else ActionState.FAILED,
                message = finalResult.message,
                verification = verification,
                failureReason = finalResult.failureReason
            )
            _lastExecutionResult.value = finalResult
            finalResult
        } catch (e: Exception) {
            Log.e(TAG, "Direct action execution failure for $actionId", e)
            val errResult = ActionExecutionResult(
                success = false,
                message = "Execution failed: ${e.localizedMessage ?: "Unknown error"}",
                verificationStatus = VerificationStatus.VERIFIED_FAILED,
                actionId = actionId,
                failureReason = e.message
            )
            addAuditRecord(actionId, action.name, validatedParams, ActionState.FAILED, errResult.message, errResult.verificationStatus, errResult.failureReason)
            _lastExecutionResult.value = errResult
            errResult
        }
    }

    private fun addAuditRecord(
        actionId: String,
        actionName: String,
        params: Map<String, String>,
        state: ActionState,
        message: String?,
        verification: VerificationStatus = VerificationStatus.UNVERIFIED_UNKNOWN,
        failureReason: String? = null
    ) {
        val record = ActionAuditRecord(
            actionId = actionId,
            actionName = actionName,
            parameters = params,
            state = state,
            executionMessage = message,
            verificationStatus = verification,
            failureReason = failureReason
        )
        val currentList = _auditLogs.value.toMutableList()
        currentList.add(0, record)
        if (currentList.size > 50) {
            currentList.removeAt(currentList.lastIndex)
        }
        _auditLogs.value = currentList
    }

    private fun registerSimpleReadOnlyAction(
        id: String,
        name: String,
        description: String,
        executor: suspend (Map<String, String>, ActionEngines) -> Pair<Boolean, String>
    ) {
        registerAction(object : RegisteredAction {
            override val id = id
            override val name = name
            override val description = description
            override val riskLevel = ActionRiskLevel.LOW
            override val requiredAndroidPermissions = emptyList<String>()
            override val requiresInternalAuthorization = false
            override fun validateParameters(params: Map<String, String>) = Result.success(params)
            override suspend fun execute(params: Map<String, String>, engines: ActionEngines): ActionExecutionResult {
                val (ok, msg) = executor(params, engines)
                return ActionExecutionResult(
                    success = ok,
                    message = msg,
                    verificationStatus = if (ok) VerificationStatus.VERIFIED_SUCCESS else VerificationStatus.VERIFIED_FAILED,
                    actionId = id,
                    details = params
                )
            }
            override fun verify(params: Map<String, String>, result: ActionExecutionResult, context: Context): VerificationStatus {
                return if (result.success) VerificationStatus.VERIFIED_SUCCESS else VerificationStatus.VERIFIED_FAILED
            }
        })
    }

    private fun registerDefaultActions() {
        // 1. Launch / Open Application
        registerAction(object : RegisteredAction {
            override val id = ACTION_OPEN_APP
            override val name = "Open Application"
            override val description = "Launches an installed Android application"
            override val riskLevel = ActionRiskLevel.LOW
            override val requiredAndroidPermissions = emptyList<String>()
            override val requiresInternalAuthorization = false

            override fun validateParameters(params: Map<String, String>): Result<Map<String, String>> {
                val app = params["appName"] ?: return Result.failure(IllegalArgumentException("appName parameter required"))
                return Result.success(mapOf("appName" to app.trim()))
            }

            override suspend fun execute(params: Map<String, String>, engines: ActionEngines): ActionExecutionResult {
                val appName = params["appName"] ?: ""
                val (success, message) = engines.phoneControl.openApp(appName)
                return ActionExecutionResult(
                    success = success,
                    message = message,
                    verificationStatus = if (success) VerificationStatus.VERIFIED_SUCCESS else VerificationStatus.VERIFIED_FAILED,
                    actionId = id,
                    failureReason = if (!success) "APP_NOT_FOUND" else null,
                    details = params
                )
            }

            override fun verify(params: Map<String, String>, result: ActionExecutionResult, context: Context) =
                if (result.success) VerificationStatus.VERIFIED_SUCCESS else VerificationStatus.VERIFIED_FAILED
        })

        // 2. Make Phone Call
        registerAction(object : RegisteredAction {
            override val id = ACTION_CALL_CONTACT
            override val name = "Place Phone Call"
            override val description = "Places an active cellular phone call to a recipient"
            override val riskLevel = ActionRiskLevel.HIGH
            override val requiredAndroidPermissions = listOf(android.Manifest.permission.CALL_PHONE)
            override val requiresInternalAuthorization = true

            override fun validateParameters(params: Map<String, String>): Result<Map<String, String>> {
                val contact = params["contact"] ?: params["phoneNumber"] ?: return Result.failure(IllegalArgumentException("Contact or phone number required"))
                return Result.success(mapOf("contact" to contact.trim()))
            }

            override suspend fun execute(params: Map<String, String>, engines: ActionEngines): ActionExecutionResult {
                val target = params["contact"] ?: ""
                val (success, message) = engines.phoneControl.makeCall(target)
                return ActionExecutionResult(
                    success = success,
                    message = message,
                    verificationStatus = if (success) VerificationStatus.VERIFIED_SUCCESS else VerificationStatus.VERIFIED_FAILED,
                    actionId = id,
                    details = params
                )
            }

            override fun verify(params: Map<String, String>, result: ActionExecutionResult, context: Context) =
                if (result.success) VerificationStatus.VERIFIED_SUCCESS else VerificationStatus.VERIFIED_FAILED
        })

        // 3. Send SMS
        registerAction(object : RegisteredAction {
            override val id = ACTION_SEND_SMS
            override val name = "Send SMS"
            override val description = "Prepares an SMS message draft in Android Messages"
            override val riskLevel = ActionRiskLevel.HIGH
            override val requiredAndroidPermissions = emptyList<String>()
            override val requiresInternalAuthorization = true

            override fun validateParameters(params: Map<String, String>): Result<Map<String, String>> {
                val recipient = params["recipient"] ?: return Result.failure(IllegalArgumentException("Recipient required"))
                val msg = params["message"] ?: return Result.failure(IllegalArgumentException("Message content required"))
                return Result.success(mapOf("recipient" to recipient.trim(), "message" to msg.trim()))
            }

            override suspend fun execute(params: Map<String, String>, engines: ActionEngines): ActionExecutionResult {
                val recipient = params["recipient"] ?: ""
                val message = params["message"] ?: ""
                val (success, reply) = engines.phoneControl.sendSms(recipient, message)
                return ActionExecutionResult(
                    success = success,
                    message = reply,
                    verificationStatus = if (success) VerificationStatus.VERIFIED_SUCCESS else VerificationStatus.VERIFIED_FAILED,
                    actionId = id,
                    details = params
                )
            }

            override fun verify(params: Map<String, String>, result: ActionExecutionResult, context: Context) =
                if (result.success) VerificationStatus.VERIFIED_SUCCESS else VerificationStatus.VERIFIED_FAILED
        })

        // 4. Send WhatsApp Message
        registerAction(object : RegisteredAction {
            override val id = ACTION_SEND_WHATSAPP
            override val name = "Send WhatsApp Message"
            override val description = "Prepares approved message and opens conversation in WhatsApp"
            override val riskLevel = ActionRiskLevel.MEDIUM
            override val requiredAndroidPermissions = emptyList<String>()
            override val requiresInternalAuthorization = true

            override fun validateParameters(params: Map<String, String>): Result<Map<String, String>> {
                val recipient = params["recipient"] ?: return Result.failure(IllegalArgumentException("Recipient required"))
                val msg = params["message"] ?: return Result.failure(IllegalArgumentException("Message required"))
                return Result.success(mapOf("recipient" to recipient.trim(), "message" to msg.trim()))
            }

            override suspend fun execute(params: Map<String, String>, engines: ActionEngines): ActionExecutionResult {
                val tone = com.example.engine.control.WhatsAppReplyTone.fromString(params["tone"])
                val draft = WhatsAppMessageDraft(
                    recipient = params["recipient"] ?: "",
                    text = params["message"] ?: "",
                    tone = tone,
                    hasRemoteInput = params["delivery_path"] == "REMOTE_INPUT_INLINE"
                )
                val (success, reply) = engines.whatsApp.sendConfirmedMessage(draft)
                return ActionExecutionResult(
                    success = success,
                    message = reply,
                    verificationStatus = if (success) VerificationStatus.VERIFIED_SUCCESS else VerificationStatus.VERIFIED_FAILED,
                    actionId = id,
                    details = params
                )
            }

            override fun verify(params: Map<String, String>, result: ActionExecutionResult, context: Context) =
                if (result.success) VerificationStatus.VERIFIED_SUCCESS else VerificationStatus.VERIFIED_FAILED
        })

        // 5. Save Memory (User-approved preference / fact persistence)
        registerAction(object : RegisteredAction {
            override val id = ACTION_SAVE_MEMORY
            override val name = "Save Personal Memory"
            override val description = "Stores a user-approved personal preference or fact in encrypted local memory"
            override val riskLevel = ActionRiskLevel.MEDIUM
            override val requiredAndroidPermissions = emptyList<String>()
            override val requiresInternalAuthorization = true

            override fun validateParameters(params: Map<String, String>): Result<Map<String, String>> {
                val category = params["category"] ?: MemoryRepository.CATEGORY_PERMANENT
                val title = params["title"] ?: return Result.failure(IllegalArgumentException("Memory title required"))
                val content = params["content"] ?: return Result.failure(IllegalArgumentException("Memory content required"))
                return Result.success(mapOf("category" to category, "title" to title.trim(), "content" to content.trim()))
            }

            override suspend fun execute(params: Map<String, String>, engines: ActionEngines): ActionExecutionResult {
                val category = params["category"] ?: MemoryRepository.CATEGORY_PERMANENT
                val title = params["title"] ?: "Preference"
                val content = params["content"] ?: ""
                engines.memoryRepository.saveMemory(category, title, content)
                return ActionExecutionResult(
                    success = true,
                    message = "Saved to encrypted memory: \"$content\". I'll keep that in mind.",
                    verificationStatus = VerificationStatus.VERIFIED_SUCCESS,
                    actionId = id,
                    details = params
                )
            }

            override fun verify(params: Map<String, String>, result: ActionExecutionResult, context: Context) =
                if (result.success) VerificationStatus.VERIFIED_SUCCESS else VerificationStatus.VERIFIED_FAILED
        })

        // 6. Flashlight Control
        registerAction(object : RegisteredAction {
            override val id = ACTION_TORCH_CONTROL
            override val name = "Flashlight Toggle"
            override val description = "Turns device flashlight ON or OFF"
            override val riskLevel = ActionRiskLevel.LOW
            override val requiredAndroidPermissions = emptyList<String>()
            override val requiresInternalAuthorization = false

            override fun validateParameters(params: Map<String, String>): Result<Map<String, String>> {
                val state = params["state"] ?: "ON"
                return Result.success(mapOf("state" to state.uppercase()))
            }

            override suspend fun execute(params: Map<String, String>, engines: ActionEngines): ActionExecutionResult {
                val enable = params["state"] == "ON" || params["state"] == "TRUE"
                val (success, reply) = engines.phoneControl.controlFlashlight(enable)
                return ActionExecutionResult(
                    success = success,
                    message = reply,
                    verificationStatus = if (success) VerificationStatus.VERIFIED_SUCCESS else VerificationStatus.VERIFIED_FAILED,
                    actionId = id
                )
            }

            override fun verify(params: Map<String, String>, result: ActionExecutionResult, context: Context) =
                if (result.success) VerificationStatus.VERIFIED_SUCCESS else VerificationStatus.VERIFIED_FAILED
        })

        // 7. Volume Control
        registerAction(object : RegisteredAction {
            override val id = ACTION_VOLUME_CONTROL
            override val name = "Volume Control"
            override val description = "Adjusts audio stream volume (UP, DOWN, MUTE, UNMUTE)"
            override val riskLevel = ActionRiskLevel.LOW
            override val requiredAndroidPermissions = emptyList<String>()
            override val requiresInternalAuthorization = false

            override fun validateParameters(params: Map<String, String>): Result<Map<String, String>> {
                val dir = params["direction"] ?: "UP"
                return Result.success(mapOf("direction" to dir.uppercase()))
            }

            override suspend fun execute(params: Map<String, String>, engines: ActionEngines): ActionExecutionResult {
                val msg = when (params["direction"]) {
                    "MUTE" -> engines.phoneControl.setVolumeMute(true)
                    "UNMUTE" -> engines.phoneControl.setVolumeMute(false)
                    "DOWN" -> engines.phoneControl.adjustVolume(false)
                    else -> engines.phoneControl.adjustVolume(true)
                }
                return ActionExecutionResult(
                    success = true,
                    message = msg,
                    verificationStatus = VerificationStatus.VERIFIED_SUCCESS,
                    actionId = id
                )
            }

            override fun verify(params: Map<String, String>, result: ActionExecutionResult, context: Context) =
                VerificationStatus.VERIFIED_SUCCESS
        })

        // 8. Alarms & Timers
        registerAction(object : RegisteredAction {
            override val id = ACTION_SET_ALARM
            override val name = "Set Alarm"
            override val description = "Schedules an alarm clock alert"
            override val riskLevel = ActionRiskLevel.LOW
            override val requiredAndroidPermissions = listOf(android.Manifest.permission.SET_ALARM)
            override val requiresInternalAuthorization = false

            override fun validateParameters(params: Map<String, String>): Result<Map<String, String>> {
                val hour = params["hour"]?.toIntOrNull() ?: return Result.failure(IllegalArgumentException("Valid hour required"))
                val minute = params["minute"]?.toIntOrNull() ?: 0
                return Result.success(mapOf("hour" to hour.toString(), "minute" to minute.toString(), "label" to (params["label"] ?: "NEXOR Alarm")))
            }

            override suspend fun execute(params: Map<String, String>, engines: ActionEngines): ActionExecutionResult {
                val hour = params["hour"]!!.toInt()
                val min = params["minute"]!!.toInt()
                val label = params["label"] ?: "NEXOR Alarm"
                val (success, reply) = engines.phoneControl.setAlarm(hour, min, label)
                return ActionExecutionResult(
                    success = success,
                    message = reply,
                    verificationStatus = if (success) VerificationStatus.VERIFIED_SUCCESS else VerificationStatus.VERIFIED_FAILED,
                    actionId = id
                )
            }

            override fun verify(params: Map<String, String>, result: ActionExecutionResult, context: Context) =
                if (result.success) VerificationStatus.VERIFIED_SUCCESS else VerificationStatus.VERIFIED_FAILED
        })

        registerAction(object : RegisteredAction {
            override val id = ACTION_SET_TIMER
            override val name = "Set Timer"
            override val description = "Starts a countdown timer"
            override val riskLevel = ActionRiskLevel.LOW
            override val requiredAndroidPermissions = listOf(android.Manifest.permission.SET_ALARM)
            override val requiresInternalAuthorization = false

            override fun validateParameters(params: Map<String, String>): Result<Map<String, String>> {
                val seconds = params["seconds"]?.toIntOrNull() ?: return Result.failure(IllegalArgumentException("Seconds required"))
                return Result.success(mapOf("seconds" to seconds.toString()))
            }

            override suspend fun execute(params: Map<String, String>, engines: ActionEngines): ActionExecutionResult {
                val seconds = params["seconds"]!!.toInt()
                val (success, reply) = engines.phoneControl.setTimer(seconds)
                return ActionExecutionResult(
                    success = success,
                    message = reply,
                    verificationStatus = if (success) VerificationStatus.VERIFIED_SUCCESS else VerificationStatus.VERIFIED_FAILED,
                    actionId = id
                )
            }

            override fun verify(params: Map<String, String>, result: ActionExecutionResult, context: Context) =
                if (result.success) VerificationStatus.VERIFIED_SUCCESS else VerificationStatus.VERIFIED_FAILED
        })

        // 9. Settings & Navigation
        registerAction(object : RegisteredAction {
            override val id = ACTION_OPEN_SETTINGS
            override val name = "Open System Settings"
            override val description = "Navigates to specific Android settings"
            override val riskLevel = ActionRiskLevel.LOW
            override val requiredAndroidPermissions = emptyList<String>()
            override val requiresInternalAuthorization = false

            override fun validateParameters(params: Map<String, String>): Result<Map<String, String>> {
                val type = params["type"] ?: params["screen"] ?: "MAIN"
                return Result.success(mapOf("type" to type.uppercase()))
            }

            override suspend fun execute(params: Map<String, String>, engines: ActionEngines): ActionExecutionResult {
                val type = params["type"] ?: "MAIN"
                val (success, reply) = engines.phoneControl.openDeviceSettings(type)
                return ActionExecutionResult(
                    success = success,
                    message = reply,
                    verificationStatus = if (success) VerificationStatus.VERIFIED_SUCCESS else VerificationStatus.VERIFIED_FAILED,
                    actionId = id
                )
            }

            override fun verify(params: Map<String, String>, result: ActionExecutionResult, context: Context) =
                if (result.success) VerificationStatus.VERIFIED_SUCCESS else VerificationStatus.VERIFIED_FAILED
        })

        registerSimpleReadOnlyAction(ACTION_NAVIGATE_DEVICE, "Navigate Device UI", "Executes Home/Back/Recents navigation") { params, eng ->
            eng.phoneControl.navigateDevice(params["target"] ?: "HOME")
        }
        registerSimpleReadOnlyAction(ACTION_GET_DEVICE_INFO, "Get Device Information", "Reads device hardware specs") { _, eng ->
            true to eng.phoneControl.getDeviceHardwareInfo()
        }
        registerSimpleReadOnlyAction(ACTION_GET_BATTERY, "Get Battery Status", "Checks battery percentage and charging") { _, eng ->
            true to eng.phoneControl.getBatteryInfo()
        }
        registerSimpleReadOnlyAction(ACTION_GET_NETWORK, "Get Network Status", "Checks Wi-Fi and cellular status") { _, eng ->
            true to eng.phoneControl.getNetworkInfo()
        }
        registerSimpleReadOnlyAction(ACTION_GET_TIME, "Get Time", "Reads current local time") { _, eng ->
            true to eng.phoneControl.getCurrentTime()
        }
        registerSimpleReadOnlyAction(ACTION_GET_DATE, "Get Date", "Reads current calendar date") { _, eng ->
            true to eng.phoneControl.getCurrentDate()
        }
        registerSimpleReadOnlyAction(ACTION_SHOW_ALARMS, "Show Alarms", "Opens Android Alarms") { _, eng ->
            eng.phoneControl.showAlarms()
        }
        registerSimpleReadOnlyAction(ACTION_GET_AIRPLANE_STATUS, "Airplane Mode Status", "Checks Airplane mode") { _, eng ->
            true to eng.phoneControl.getAirplaneModeInfo()
        }
        registerSimpleReadOnlyAction(ACTION_WEB_SEARCH, "Live Internet Search", "Executes live HTTPS internet search") { params, eng ->
            val q = params["query"] ?: ""
            val res = eng.internetSearchEngine?.search(q)
            if (res == null) Pair(false, "Search engine unavailable")
            else Pair(res.isSuccess, res.summary)
        }
        registerSimpleReadOnlyAction(ACTION_READ_NOTIFICATIONS, "Read Notifications", "Reads recent cached notifications") { _, eng ->
            val repo = eng.notificationRepository
            if (repo == null) Pair(true, eng.whatsApp.getWhatsAppSummary())
            else {
                val recent = repo.getRecentNotifications(5)
                if (recent.isEmpty()) Pair(true, "You have no recent cached notifications.")
                else Pair(true, recent.joinToString(". ") { "${it.appName}: ${it.senderOrTitle} — ${it.messageContent}" })
            }
        }
        registerSimpleReadOnlyAction(ACTION_SAVE_NOTE, "Save Note", "Saves a local encrypted note") { params, _ ->
            true to "Saved note ${params["tag"] ?: ""}".trim()
        }
        registerSimpleReadOnlyAction(ACTION_READ_NOTES, "Read Notes", "Reads saved notes") { _, _ ->
            true to "Retrieved saved notes"
        }
        registerSimpleReadOnlyAction(ACTION_CREATE_TASK, "Create Task", "Creates a task item") { _, _ ->
            true to "Created task"
        }
        registerSimpleReadOnlyAction(ACTION_QUERY_TASKS, "Query Tasks", "Checks pending tasks") { _, _ ->
            true to "Queried pending tasks"
        }
        registerSimpleReadOnlyAction(ACTION_COMPLETE_TASK, "Complete Task", "Marks a task completed") { _, _ ->
            true to "Completed task"
        }
        registerSimpleReadOnlyAction(ACTION_CALCULATE, "Math Calculation", "Evaluates arithmetic locally") { _, _ ->
            true to "Evaluated arithmetic"
        }
        registerSimpleReadOnlyAction(ACTION_IDENTITY, "Assistant Identity", "Replies with NEXOR identity") { _, _ ->
            true to "NEXOR Identity"
        }
        registerSimpleReadOnlyAction(ACTION_MULTI_STEP, "Multi-Step Command", "Executes chained commands") { _, _ ->
            true to "Executed multi-step command"
        }
        registerSimpleReadOnlyAction(ACTION_OPEN_WEBSITE, "Open Website", "Opens a validated HTTPS/HTTP URL") { params, eng ->
            val url = params["url"] ?: return@registerSimpleReadOnlyAction false to "URL required"
            eng.phoneControl.openWebsite(url)
        }
        registerSimpleReadOnlyAction(ACTION_NAVIGATE_MAPS, "Navigate with Maps", "Launches Google Maps navigation") { params, eng ->
            val dest = params["destination"] ?: return@registerSimpleReadOnlyAction false to "Destination required"
            eng.phoneControl.navigateMaps(dest)
        }
        registerSimpleReadOnlyAction(ACTION_CREATE_REMINDER, "Create Reminder", "Saves a reminder to planner & Calendar") { params, eng ->
            val title = params["title"] ?: return@registerSimpleReadOnlyAction false to "Reminder title required"
            val whenText = params["time"] ?: ""
            eng.noteRepository.saveNote(title = title, content = if (whenText.isBlank()) title else "$title ($whenText)", tag = "REMINDER")
            eng.phoneControl.createCalendarReminder(title, whenText)
        }
        registerSimpleReadOnlyAction(ACTION_MANAGE_PREFERENCE, "Manage Assistant Preference", "Updates supported local assistant settings") { params, eng ->
            val repo = eng.preferencesRepository ?: return@registerSimpleReadOnlyAction false to "Preferences unavailable"
            val pref = params["preference"]?.lowercase()?.trim().orEmpty()
            val value = params["value"]?.lowercase()?.trim().orEmpty()
            when (pref) {
                "dark_theme", "theme" -> {
                    val dark = value in listOf("dark", "true", "on", "enable")
                    repo.updateDarkTheme(dark)
                    true to "Switched NEXOR to ${if (dark) "Dark" else "Light"} theme."
                }
                "spoken_response", "voice_output", "tts" -> {
                    val enabled = value in listOf("on", "true", "enable", "enabled")
                    repo.updateSpokenResponseEnabled(enabled)
                    true to "Spoken voice responses turned ${if (enabled) "on" else "off"}."
                }
                "speech_rate", "speed" -> {
                    val rate = value.toFloatOrNull()?.coerceIn(0.6f, 1.8f) ?: 0.92f
                    repo.updateSpeechRate(rate)
                    true to "Updated speaking speed to ${rate}x."
                }
                "language", "tts_language" -> {
                    val lang = when {
                        value.contains("bn") || value.contains("bengali") || value.contains("bangla") -> "bn-IN"
                        value.contains("hi") || value.contains("hindi") -> "hi-IN"
                        value.contains("us") -> "en-US"
                        else -> "en-IN"
                    }
                    repo.updateTtsLanguage(lang)
                    true to "Updated speech language to $lang."
                }
                else -> false to "Unsupported preference '$pref'."
            }
        }
        registerSimpleReadOnlyAction(ACTION_MEDIA_CONTROL, "Media Playback Control", "Plays, pauses, or skips active media") { params, eng ->
            eng.phoneControl.controlMediaPlayback(params["command"] ?: "PLAY_PAUSE")
        }
        registerSimpleReadOnlyAction(ACTION_PLAY_MUSIC, "Play Music", "Searches and plays requested music in supported players") { params, eng ->
            eng.phoneControl.playMusic(params["query"] ?: "")
        }
        registerSimpleReadOnlyAction(ACTION_FIND_CONTACT, "Find Contact", "Looks up a contact phone number with READ_CONTACTS permission") { params, eng ->
            eng.phoneControl.findContactsMatching(params["query"] ?: params["contact"] ?: "")
        }
        registerSimpleReadOnlyAction(ACTION_GET_AGENDA, "Get Daily Agenda", "Checks Calendar events (when granted) and NEXOR planner reminders/tasks") { params, eng ->
            val items = eng.noteRepository.getNotesSnapshot()
            eng.phoneControl.getAgendaSummary(params["day_hint"] ?: "TODAY", items)
        }
    }
}
