package com.example.engine.control.action

import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.repository.MemoryRepository
import com.example.data.repository.NoteRepository
import com.example.engine.control.PhoneControlEngine
import com.example.engine.control.WhatsAppController
import com.example.engine.control.WhatsAppMessageDraft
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
    val expiresAt: Long = System.currentTimeMillis() + 180_000L, // 3 minutes expiration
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
    val memoryRepository: MemoryRepository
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
        const val ACTION_SET_TIMER = "ACTION_SET_TIMER"
        const val ACTION_GET_DEVICE_INFO = "ACTION_GET_DEVICE_INFO"
        const val ACTION_GET_BATTERY = "ACTION_GET_BATTERY"
        const val ACTION_OPEN_SETTINGS = "ACTION_OPEN_SETTINGS"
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

        // Parameter modification invalidates any prior approval and resets to PENDING_APPROVAL
        val updated = current.copy(
            parameters = validated,
            state = ActionState.PENDING_APPROVAL,
            parameterFingerprint = ActionRequest.computeFingerprint(validated),
            targetRecipient = validated["recipient"] ?: validated["contact"] ?: current.targetRecipient,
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

        // Check if authorization was required but not granted
        if (action.requiresInternalAuthorization && current.state != ActionState.APPROVED) {
            return ActionExecutionResult(
                success = false,
                message = "Action requires explicit user approval before execution.",
                verificationStatus = VerificationStatus.VERIFIED_FAILED,
                actionId = current.actionId,
                failureReason = "UNAUTHORIZED"
            )
        }

        // Check Android OS permissions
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

        // Prevent duplicate execution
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
     * Executes non-sensitive actions directly through the registered pipeline (THINK -> PREPARE -> EXECUTE -> VERIFY).
     */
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

        // If action requires authorization, it cannot be run directly without approval
        if (action.requiresInternalAuthorization) {
            return ActionExecutionResult(
                success = false,
                message = "This action requires explicit user authorization before execution.",
                verificationStatus = VerificationStatus.VERIFIED_FAILED,
                actionId = actionId,
                failureReason = "AUTHORIZATION_REQUIRED"
            )
        }

        // Check Android OS permissions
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

    private fun registerDefaultActions() {
        // 1. Launch / Open Application
        registerAction(object : RegisteredAction {
            override val id = "ACTION_OPEN_APP"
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

            override fun verify(params: Map<String, String>, result: ActionExecutionResult, context: Context): VerificationStatus {
                return if (result.success) VerificationStatus.VERIFIED_SUCCESS else VerificationStatus.VERIFIED_FAILED
            }
        })

        // 2. Make Phone Call (ACTION_CALL or ACTION_DIAL)
        registerAction(object : RegisteredAction {
            override val id = "ACTION_CALL_CONTACT"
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

            override fun verify(params: Map<String, String>, result: ActionExecutionResult, context: Context): VerificationStatus {
                return if (result.success) VerificationStatus.VERIFIED_SUCCESS else VerificationStatus.VERIFIED_FAILED
            }
        })

        // 3. Send SMS (Prefilled or Direct with approval)
        registerAction(object : RegisteredAction {
            override val id = "ACTION_SEND_SMS"
            override val name = "Send SMS"
            override val description = "Prepares and dispatches an SMS message to a recipient"
            override val riskLevel = ActionRiskLevel.HIGH
            override val requiredAndroidPermissions = emptyList<String>() // Uses Intent.ACTION_SENDTO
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

            override fun verify(params: Map<String, String>, result: ActionExecutionResult, context: Context): VerificationStatus {
                return if (result.success) VerificationStatus.VERIFIED_SUCCESS else VerificationStatus.VERIFIED_FAILED
            }
        })

        // 4. Send WhatsApp Message
        registerAction(object : RegisteredAction {
            override val id = "ACTION_SEND_WHATSAPP"
            override val name = "Send WhatsApp Message"
            override val description = "Prepares approved message and opens conversation with recipient in WhatsApp"
            override val riskLevel = ActionRiskLevel.MEDIUM
            override val requiredAndroidPermissions = emptyList<String>()
            override val requiresInternalAuthorization = true

            override fun validateParameters(params: Map<String, String>): Result<Map<String, String>> {
                val recipient = params["recipient"] ?: return Result.failure(IllegalArgumentException("Recipient required"))
                val msg = params["message"] ?: return Result.failure(IllegalArgumentException("Message required"))
                return Result.success(mapOf("recipient" to recipient.trim(), "message" to msg.trim()))
            }

            override suspend fun execute(params: Map<String, String>, engines: ActionEngines): ActionExecutionResult {
                val draft = WhatsAppMessageDraft(params["recipient"] ?: "", params["message"] ?: "")
                val (success, reply) = engines.whatsApp.sendConfirmedMessage(draft)
                // Never claim message was delivered if handoff to WhatsApp requires user tap
                val honestMessage = if (success) {
                    "Opened WhatsApp with your approved draft for ${draft.recipient}. Tap send inside WhatsApp to dispatch."
                } else {
                    reply
                }
                return ActionExecutionResult(
                    success = success,
                    message = honestMessage,
                    verificationStatus = if (success) VerificationStatus.VERIFIED_SUCCESS else VerificationStatus.VERIFIED_FAILED,
                    actionId = id,
                    details = params
                )
            }

            override fun verify(params: Map<String, String>, result: ActionExecutionResult, context: Context): VerificationStatus {
                return if (result.success) VerificationStatus.VERIFIED_SUCCESS else VerificationStatus.VERIFIED_FAILED
            }
        })

        // 5. Flashlight Control
        registerAction(object : RegisteredAction {
            override val id = "ACTION_TORCH_CONTROL"
            override val name = "Flashlight Toggle"
            override val description = "Turns device flashlight ON or OFF"
            override val riskLevel = ActionRiskLevel.LOW
            override val requiredAndroidPermissions = emptyList<String>()
            override val requiresInternalAuthorization = false

            override fun validateParameters(params: Map<String, String>): Result<Map<String, String>> {
                val state = params["state"] ?: "TOGGLE"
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

            override fun verify(params: Map<String, String>, result: ActionExecutionResult, context: Context): VerificationStatus {
                return if (result.success) VerificationStatus.VERIFIED_SUCCESS else VerificationStatus.VERIFIED_FAILED
            }
        })

        // 6. Volume Control
        registerAction(object : RegisteredAction {
            override val id = "ACTION_VOLUME_CONTROL"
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

            override fun verify(params: Map<String, String>, result: ActionExecutionResult, context: Context): VerificationStatus {
                return VerificationStatus.VERIFIED_SUCCESS
            }
        })

        // 7. Alarms & Timers
        registerAction(object : RegisteredAction {
            override val id = "ACTION_SET_ALARM"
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

            override fun verify(params: Map<String, String>, result: ActionExecutionResult, context: Context): VerificationStatus {
                return if (result.success) VerificationStatus.VERIFIED_SUCCESS else VerificationStatus.VERIFIED_FAILED
            }
        })

        registerAction(object : RegisteredAction {
            override val id = "ACTION_SET_TIMER"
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

            override fun verify(params: Map<String, String>, result: ActionExecutionResult, context: Context): VerificationStatus {
                return if (result.success) VerificationStatus.VERIFIED_SUCCESS else VerificationStatus.VERIFIED_FAILED
            }
        })

        // 8. Device Hardware Information
        registerAction(object : RegisteredAction {
            override val id = "ACTION_GET_DEVICE_INFO"
            override val name = "Get Device Information"
            override val description = "Reads device hardware specifications and RAM"
            override val riskLevel = ActionRiskLevel.LOW
            override val requiredAndroidPermissions = emptyList<String>()
            override val requiresInternalAuthorization = false

            override fun validateParameters(params: Map<String, String>) = Result.success(params)

            override suspend fun execute(params: Map<String, String>, engines: ActionEngines): ActionExecutionResult {
                val info = engines.phoneControl.getDeviceHardwareInfo()
                return ActionExecutionResult(
                    success = true,
                    message = info,
                    verificationStatus = VerificationStatus.VERIFIED_SUCCESS,
                    actionId = id
                )
            }

            override fun verify(params: Map<String, String>, result: ActionExecutionResult, context: Context) = VerificationStatus.VERIFIED_SUCCESS
        })

        // 9. Battery Status
        registerAction(object : RegisteredAction {
            override val id = "ACTION_GET_BATTERY"
            override val name = "Get Battery Status"
            override val description = "Checks battery percentage and charging state"
            override val riskLevel = ActionRiskLevel.LOW
            override val requiredAndroidPermissions = emptyList<String>()
            override val requiresInternalAuthorization = false

            override fun validateParameters(params: Map<String, String>) = Result.success(params)

            override suspend fun execute(params: Map<String, String>, engines: ActionEngines): ActionExecutionResult {
                val batt = engines.phoneControl.getBatteryInfo()
                return ActionExecutionResult(
                    success = true,
                    message = batt,
                    verificationStatus = VerificationStatus.VERIFIED_SUCCESS,
                    actionId = id
                )
            }

            override fun verify(params: Map<String, String>, result: ActionExecutionResult, context: Context) = VerificationStatus.VERIFIED_SUCCESS
        })

        // 10. Open System Settings
        registerAction(object : RegisteredAction {
            override val id = "ACTION_OPEN_SETTINGS"
            override val name = "Open System Settings"
            override val description = "Navigates to specific Android settings (WIFI, BLUETOOTH, APPS, etc.)"
            override val riskLevel = ActionRiskLevel.LOW
            override val requiredAndroidPermissions = emptyList<String>()
            override val requiresInternalAuthorization = false

            override fun validateParameters(params: Map<String, String>): Result<Map<String, String>> {
                val type = params["type"] ?: "MAIN"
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

            override fun verify(params: Map<String, String>, result: ActionExecutionResult, context: Context): VerificationStatus {
                return if (result.success) VerificationStatus.VERIFIED_SUCCESS else VerificationStatus.VERIFIED_FAILED
            }
        })
    }
}
