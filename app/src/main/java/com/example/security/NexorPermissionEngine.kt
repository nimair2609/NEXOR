package com.example.security

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.ActivityManager
import android.app.AlarmManager
import android.app.AppOpsManager
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.os.UserManager
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.core.content.ContextCompat
import com.example.receiver.NexorDeviceAdminReceiver
import com.example.service.NexorAccessibilityService
import com.example.service.NexorNotificationListenerService
import com.example.telecom.DialerRoleManager
import com.example.telecom.DialerRoleStatus

enum class PermissionState {
    GRANTED,
    NOT_GRANTED,
    RESTRICTED_OR_UNAVAILABLE
}

data class PermissionAuditItem(
    val id: String,
    val title: String,
    val purpose: String,
    val state: PermissionState,
    val isServiceBound: Boolean? = null,
    val serviceBindingDetail: String? = null,
    val restrictedReason: String? = null,
    val diagnosticDetail: String = "",
    val lastVerifiedTimestampMs: Long = 0L,
    val supportsRestrictedSettingsUnlock: Boolean = false
)

data class PermissionSnapshot(
    val items: List<PermissionAuditItem> = emptyList(),
    val lastVerifiedAtMs: Long = 0L,
    val isSideloadedApp: Boolean = false,
    val isRestrictedSettingsBlocked: Boolean = false,
    val installerPackageName: String? = null,
    val hasRestrictedSettingsGuideNeeded: Boolean = false,
    val dialerRoleStatus: DialerRoleStatus = DialerRoleStatus(),
    val isNotificationListenerGranted: Boolean = false,
    val isNotificationListenerBound: Boolean = false,
    val isAccessibilityEnabledInSettings: Boolean = false,
    val isAccessibilityBound: Boolean = false,
    val isMicGranted: Boolean = false,
    val isPostNotificationsGranted: Boolean = true,
    val isContactsGranted: Boolean = false,
    val isCallPhoneGranted: Boolean = false,
    val isCameraGranted: Boolean = false,
    val isReadPhoneStateGranted: Boolean = false,
    val isAnswerPhoneCallsGranted: Boolean = false,
    val isBatteryOptimizedIgnored: Boolean = false,
    val isExactAlarmsGranted: Boolean = false,
    val isMediaAudioGranted: Boolean = false,
    val isDeviceAdminGranted: Boolean = false,
    val isBluetoothConnectGranted: Boolean = true
) {
    fun itemFor(id: String): PermissionAuditItem? = items.firstOrNull { it.id == id }
}

/**
 * Live OS-verified permission & special-access engine.
 * Never persists fake permission state; every evaluation queries Android system managers directly.
 */
object NexorPermissionEngine {

    const val PERM_DEFAULT_DIALER = "default_dialer"
    const val PERM_NOTIFICATION_LISTENER = "notification_listener"
    const val PERM_ACCESSIBILITY = "accessibility_service"
    const val PERM_DEVICE_ADMIN = "device_admin_lock"
    const val PERM_MICROPHONE = "record_audio"
    const val PERM_POST_NOTIFICATIONS = "post_notifications"
    const val PERM_CONTACTS = "read_contacts"
    const val PERM_CALL_PHONE = "call_phone"
    const val PERM_CAMERA = "camera"
    const val PERM_READ_PHONE_STATE = "read_phone_state"
    const val PERM_ANSWER_PHONE_CALLS = "answer_phone_calls"
    const val PERM_BLUETOOTH_CONNECT = "bluetooth_connect"
    const val PERM_BATTERY_EXEMPTION = "battery_optimization"
    const val PERM_EXACT_ALARMS = "exact_alarms"
    const val PERM_MEDIA_AUDIO = "read_media_audio"

    private const val OPSTR_ACCESS_RESTRICTED_SETTINGS = "android:access_restricted_settings"
    private val TRUSTED_STORE_INSTALLERS = setOf(
        "com.android.vending",
        "com.heytap.market",
        "com.oppo.market"
    )

    fun evaluate(
        context: Context,
        dialerRoleManager: DialerRoleManager = DialerRoleManager(context),
        nowMs: Long = System.currentTimeMillis(),
        attemptServiceRebind: Boolean = true
    ): PermissionSnapshot {
        val appContext = context.applicationContext
        val pm = appContext.packageManager
        val userManager = appContext.getSystemService(Context.USER_SERVICE) as? UserManager
        val dpm = appContext.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
        val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager

        val installerPkg = resolveInstallerPackageName(appContext)
        val isSideloaded = installerPkg == null || !TRUSTED_STORE_INSTALLERS.contains(installerPkg)
        val restrictedSettingsBlocked = isRestrictedSettingsActive(appContext)

        // 1. Default Dialer Role (RoleManager.ROLE_DIALER)
        val roleStatus = dialerRoleManager.getStatus()
        val dialerState = when {
            roleStatus.isNexorDefaultDialer -> PermissionState.GRANTED
            roleStatus.isRestrictedOrUnavailable -> PermissionState.RESTRICTED_OR_UNAVAILABLE
            else -> PermissionState.NOT_GRANTED
        }
        val dialerDetail = when (dialerState) {
            PermissionState.GRANTED ->
                "ROLE_DIALER active (${appContext.packageName}). NexorInCallService eligible."
            PermissionState.RESTRICTED_OR_UNAVAILABLE ->
                roleStatus.unavailableReason ?: "Default Phone role unavailable on this device/profile."
            PermissionState.NOT_GRANTED -> {
                val holder = roleStatus.currentDefaultDialerPackage ?: "System Phone"
                if (roleStatus.roleLostToOtherDialer) {
                    "Replaced by another dialer ($holder). Tap Retry to re-request ROLE_DIALER."
                } else {
                    "Current default dialer: $holder"
                }
            }
        }

        // 2. Notification Listener Service
        val notifGranted = NexorNotificationListenerService.isAccessGrantedBySystem(appContext)
        if (notifGranted && attemptServiceRebind && !NexorNotificationListenerService.isListenerConnected.value) {
            NexorNotificationListenerService.requestRebindIfPermitted(appContext)
        }
        val notifBound = NexorNotificationListenerService.isListenerConnected.value
        val isLowRam = am?.isLowRamDevice == true
        val notifState = when {
            notifGranted -> PermissionState.GRANTED
            isLowRam || restrictedSettingsBlocked -> PermissionState.RESTRICTED_OR_UNAVAILABLE
            else -> PermissionState.NOT_GRANTED
        }
        val notifRestrictedReason = when {
            notifGranted -> null
            isLowRam -> "Android Go / Low-RAM profile restricts NotificationListenerService."
            restrictedSettingsBlocked ->
                "Blocked by Android 13-16 Restricted Settings for sideloaded APKs. Open App Info -> top-right menu (⋮) -> Allow restricted settings."
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && isSideloaded ->
                "If toggle is greyed out on Android 13-16 / ColorOS, open App Info -> ⋮ -> Allow restricted settings."
            else -> null
        }
        val notifBindingLabel = when {
            notifGranted && notifBound -> "Service Bound & Listening"
            notifGranted && !notifBound -> "Granted — Rebinding with Android"
            else -> "Not Connected"
        }

        // 3. Accessibility Service
        val accEnabledInSettings = NexorAccessibilityService.isEnabledInSystemSettings(appContext)
        val accBound = NexorAccessibilityService.isServiceEnabled()
        val accEffectiveGranted = accEnabledInSettings || accBound
        val accPolicyBlocked = isAccessibilityBlockedByAdmin(appContext, dpm)
        val accState = when {
            accEffectiveGranted -> PermissionState.GRANTED
            accPolicyBlocked || restrictedSettingsBlocked -> PermissionState.RESTRICTED_OR_UNAVAILABLE
            else -> PermissionState.NOT_GRANTED
        }
        val accRestrictedReason = when {
            accEffectiveGranted -> null
            accPolicyBlocked -> "Device admin policy restricts Accessibility services for this package."
            restrictedSettingsBlocked ->
                "Blocked by Android 13-16 Restricted Settings. Open App Info -> ⋮ -> Allow restricted settings, then enable NEXOR in Accessibility."
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && isSideloaded ->
                "On sideloaded Android 13-16 / OPPO ColorOS APKs, first allow Restricted Settings in App Info (⋮) before enabling Accessibility."
            else -> null
        }
        val accBindingLabel = when {
            accBound -> "Service Connected & Ready"
            accEnabledInSettings -> "Enabled in Settings — Waiting for OS bind"
            else -> "Disabled"
        }

        // 4. Runtime & Battery Checks
        val micEval = evalRuntimePermission(
            appContext,
            pm,
            userManager,
            Manifest.permission.RECORD_AUDIO,
            null
        )
        val postNotifEval = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            evalRuntimePermission(appContext, pm, userManager, Manifest.permission.POST_NOTIFICATIONS)
        } else {
            RuntimeEval(PermissionState.GRANTED, null, "Auto-granted below Android 13")
        }
        val contactsEval = evalRuntimePermission(appContext, pm, userManager, Manifest.permission.READ_CONTACTS)
        val callEval = evalRuntimePermission(
            appContext,
            pm,
            userManager,
            Manifest.permission.CALL_PHONE,
            UserManager.DISALLOW_OUTGOING_CALLS
        )
        val cameraEval = evalRuntimePermission(appContext, pm, userManager, Manifest.permission.CAMERA)
        val phoneStateEval = evalRuntimePermission(appContext, pm, userManager, Manifest.permission.READ_PHONE_STATE)
        val answerCallsEval = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            evalRuntimePermission(appContext, pm, userManager, Manifest.permission.ANSWER_PHONE_CALLS)
        } else {
            RuntimeEval(PermissionState.GRANTED, null, "Auto-granted below Android 8")
        }

        val batteryIgnored = try {
            powerManager?.isIgnoringBatteryOptimizations(appContext.packageName) ?: false
        } catch (_: Exception) {
            false
        }
        val batteryState = if (batteryIgnored) PermissionState.GRANTED else PermissionState.NOT_GRANTED

        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        val exactAlarmsGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                alarmManager?.canScheduleExactAlarms() == true
            } catch (_: Exception) {
                false
            }
        } else {
            true
        }
        val exactAlarmsState = if (exactAlarmsGranted) PermissionState.GRANTED else PermissionState.NOT_GRANTED

        val mediaAudioEval = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            evalRuntimePermission(appContext, pm, userManager, Manifest.permission.READ_MEDIA_AUDIO)
        } else {
            RuntimeEval(
                PermissionState.GRANTED,
                null,
                "Audio picker supported without broad storage permission below Android 13"
            )
        }

        val bluetoothConnectEval = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            evalRuntimePermission(appContext, pm, userManager, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            RuntimeEval(PermissionState.GRANTED, null, "Auto-granted below Android 12")
        }

        val deviceAdminGranted = try {
            dpm?.isAdminActive(NexorDeviceAdminReceiver.componentName(appContext)) == true
        } catch (_: Exception) {
            false
        }
        val deviceAdminState = if (deviceAdminGranted) PermissionState.GRANTED else PermissionState.NOT_GRANTED

        val items = listOf(
            PermissionAuditItem(
                id = PERM_DEFAULT_DIALER,
                title = "Default Phone App (ROLE_DIALER)",
                purpose = "Allows NEXOR InCallService & Dialer UI to manage SIM calls. System dialer stays default unless you opt in.",
                state = dialerState,
                restrictedReason = if (dialerState == PermissionState.RESTRICTED_OR_UNAVAILABLE) roleStatus.unavailableReason else null,
                diagnosticDetail = dialerDetail,
                lastVerifiedTimestampMs = nowMs
            ),
            PermissionAuditItem(
                id = PERM_NOTIFICATION_LISTENER,
                title = "Notification Listener Access",
                purpose = "Reads unread notifications and WhatsApp messages aloud when asked; OTP and banking alerts are filtered out.",
                state = notifState,
                isServiceBound = notifBound,
                serviceBindingDetail = notifBindingLabel,
                restrictedReason = notifRestrictedReason,
                diagnosticDetail = "$notifBindingLabel • Verified via NotificationManager",
                lastVerifiedTimestampMs = nowMs,
                supportsRestrictedSettingsUnlock = !notifGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
            ),
            PermissionAuditItem(
                id = PERM_ACCESSIBILITY,
                title = "Accessibility Navigation Service",
                purpose = "Optional service for voice-triggered Home / Back / Recents actions. Screen content retrieval remains disabled.",
                state = accState,
                isServiceBound = accBound,
                serviceBindingDetail = accBindingLabel,
                restrictedReason = accRestrictedReason,
                diagnosticDetail = "$accBindingLabel • Verified via AccessibilityManager & Settings.Secure",
                lastVerifiedTimestampMs = nowMs,
                supportsRestrictedSettingsUnlock = !accEffectiveGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
            ),
            PermissionAuditItem(
                id = PERM_DEVICE_ADMIN,
                title = "Device Admin Lock Control",
                purpose = "Optional fallback policy permitting instant voice-triggered screen locking.",
                state = deviceAdminState,
                diagnosticDetail = if (deviceAdminGranted) {
                    "Active Device Admin (force-lock enabled)"
                } else {
                    "Optional — Enable Accessibility or Device Admin for voice screen lock"
                },
                lastVerifiedTimestampMs = nowMs
            ),
            PermissionAuditItem(
                id = PERM_MICROPHONE,
                title = "Microphone (RECORD_AUDIO)",
                purpose = "Voice commands, \"Hey NR\" wake phrase, and local voice enrollment.",
                state = micEval.state,
                restrictedReason = micEval.restrictedReason,
                diagnosticDetail = micEval.detail,
                lastVerifiedTimestampMs = nowMs
            ),
            PermissionAuditItem(
                id = PERM_POST_NOTIFICATIONS,
                title = "Notifications (POST_NOTIFICATIONS)",
                purpose = "Foreground voice guard status, call controls, and boot resume alerts on Android 13+.",
                state = postNotifEval.state,
                restrictedReason = postNotifEval.restrictedReason,
                diagnosticDetail = postNotifEval.detail,
                lastVerifiedTimestampMs = nowMs
            ),
            PermissionAuditItem(
                id = PERM_CONTACTS,
                title = "Contacts (READ_CONTACTS)",
                purpose = "Resolves spoken contact names locally for calls and WhatsApp drafts.",
                state = contactsEval.state,
                restrictedReason = contactsEval.restrictedReason,
                diagnosticDetail = contactsEval.detail,
                lastVerifiedTimestampMs = nowMs
            ),
            PermissionAuditItem(
                id = PERM_CALL_PHONE,
                title = "Phone Calls (CALL_PHONE)",
                purpose = "Places user-confirmed phone calls via Android Telecom.",
                state = callEval.state,
                restrictedReason = callEval.restrictedReason,
                diagnosticDetail = callEval.detail,
                lastVerifiedTimestampMs = nowMs
            ),
            PermissionAuditItem(
                id = PERM_CAMERA,
                title = "Camera / Flashlight (CAMERA)",
                purpose = "Controls device flashlight hardware on your command.",
                state = cameraEval.state,
                restrictedReason = cameraEval.restrictedReason,
                diagnosticDetail = cameraEval.detail,
                lastVerifiedTimestampMs = nowMs
            ),
            PermissionAuditItem(
                id = PERM_READ_PHONE_STATE,
                title = "Phone State (READ_PHONE_STATE)",
                purpose = "Detects incoming/active call state transitions cleanly.",
                state = phoneStateEval.state,
                restrictedReason = phoneStateEval.restrictedReason,
                diagnosticDetail = phoneStateEval.detail,
                lastVerifiedTimestampMs = nowMs
            ),
            PermissionAuditItem(
                id = PERM_ANSWER_PHONE_CALLS,
                title = "Answer Calls (ANSWER_PHONE_CALLS)",
                purpose = "Supports Telecom incoming call controls on manual tap.",
                state = answerCallsEval.state,
                restrictedReason = answerCallsEval.restrictedReason,
                diagnosticDetail = answerCallsEval.detail,
                lastVerifiedTimestampMs = nowMs
            ),
            PermissionAuditItem(
                id = PERM_BATTERY_EXEMPTION,
                title = "Battery Optimization Exemption",
                purpose = "Prevents OPPO ColorOS from terminating wake-word and listener services in background.",
                state = batteryState,
                diagnosticDetail = if (batteryIgnored) {
                    "Unrestricted battery mode active"
                } else {
                    "Optimized by OS/ColorOS — tap Open Settings to allow background activity"
                },
                lastVerifiedTimestampMs = nowMs
            ),
            PermissionAuditItem(
                id = PERM_EXACT_ALARMS,
                title = "Exact Alarms & Reminders (SCHEDULE_EXACT_ALARM)",
                purpose = "Fires scheduled alarms and reminders on the exact minute even in Doze mode.",
                state = exactAlarmsState,
                diagnosticDetail = if (exactAlarmsGranted) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        "Granted — canScheduleExactAlarms() = true"
                    } else {
                        "Auto-granted below Android 12"
                    }
                } else {
                    "Not granted — tap Open Settings to allow Alarms & Reminders for NEXOR"
                },
                lastVerifiedTimestampMs = nowMs
            ),
            PermissionAuditItem(
                id = PERM_MEDIA_AUDIO,
                title = "Music & Local Audio (READ_MEDIA_AUDIO)",
                purpose = "Indexes on-device audio tracks in MediaStore so ExoPlayer can play local music by title or artist.",
                state = mediaAudioEval.state,
                restrictedReason = mediaAudioEval.restrictedReason,
                diagnosticDetail = mediaAudioEval.detail,
                lastVerifiedTimestampMs = nowMs
            ),
            PermissionAuditItem(
                id = PERM_BLUETOOTH_CONNECT,
                title = "Bluetooth Audio Routing (BLUETOOTH_CONNECT)",
                purpose = "Detects Bluetooth headset/speaker routing for calls and music playback.",
                state = bluetoothConnectEval.state,
                restrictedReason = bluetoothConnectEval.restrictedReason,
                diagnosticDetail = bluetoothConnectEval.detail,
                lastVerifiedTimestampMs = nowMs
            )
        )

        val restrictedGuideNeeded = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            (!notifGranted || !accEffectiveGranted) &&
            (restrictedSettingsBlocked || isSideloaded)

        return PermissionSnapshot(
            items = items,
            lastVerifiedAtMs = nowMs,
            isSideloadedApp = isSideloaded,
            isRestrictedSettingsBlocked = restrictedSettingsBlocked,
            installerPackageName = installerPkg,
            hasRestrictedSettingsGuideNeeded = restrictedGuideNeeded,
            dialerRoleStatus = roleStatus,
            isNotificationListenerGranted = notifGranted,
            isNotificationListenerBound = notifBound,
            isAccessibilityEnabledInSettings = accEnabledInSettings,
            isAccessibilityBound = accBound,
            isMicGranted = micEval.state == PermissionState.GRANTED,
            isPostNotificationsGranted = postNotifEval.state == PermissionState.GRANTED,
            isContactsGranted = contactsEval.state == PermissionState.GRANTED,
            isCallPhoneGranted = callEval.state == PermissionState.GRANTED,
            isCameraGranted = cameraEval.state == PermissionState.GRANTED,
            isReadPhoneStateGranted = phoneStateEval.state == PermissionState.GRANTED,
            isAnswerPhoneCallsGranted = answerCallsEval.state == PermissionState.GRANTED,
            isBatteryOptimizedIgnored = batteryIgnored,
            isExactAlarmsGranted = exactAlarmsGranted,
            isMediaAudioGranted = mediaAudioEval.state == PermissionState.GRANTED,
            isDeviceAdminGranted = deviceAdminGranted,
            isBluetoothConnectGranted = bluetoothConnectEval.state == PermissionState.GRANTED
        )
    }

    private data class RuntimeEval(
        val state: PermissionState,
        val restrictedReason: String?,
        val detail: String
    )

    private fun evalRuntimePermission(
        context: Context,
        pm: PackageManager,
        userManager: UserManager?,
        permission: String,
        userRestrictionKey: String? = null
    ): RuntimeEval {
        val granted = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            return RuntimeEval(PermissionState.GRANTED, null, "Granted by OS")
        }
        val revokedByPolicy = try {
            pm.isPermissionRevokedByPolicy(permission, context.packageName)
        } catch (_: Exception) {
            false
        }
        val userRestricted = userRestrictionKey != null && try {
            userManager?.hasUserRestriction(userRestrictionKey) == true
        } catch (_: Exception) {
            false
        }
        return if (revokedByPolicy || userRestricted) {
            val reason = if (revokedByPolicy) {
                "Permission revoked/locked by device enterprise policy."
            } else {
                "Restricted by Android user profile policy ($userRestrictionKey)."
            }
            RuntimeEval(PermissionState.RESTRICTED_OR_UNAVAILABLE, reason, reason)
        } else {
            RuntimeEval(PermissionState.NOT_GRANTED, null, "Not granted — tap Open Settings or trigger feature prompt")
        }
    }

    internal fun resolveInstallerPackageName(context: Context): String? {
        val pm = context.packageManager
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val info = pm.getInstallSourceInfo(context.packageName)
                info.installingPackageName ?: info.initiatingPackageName
            } else {
                @Suppress("DEPRECATION")
                pm.getInstallerPackageName(context.packageName)
            }
        } catch (_: Exception) {
            null
        }
    }

    internal fun isRestrictedSettingsActive(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        return try {
            val mode = appOps.unsafeCheckOpNoThrow(
                OPSTR_ACCESS_RESTRICTED_SETTINGS,
                Process.myUid(),
                context.packageName
            )
            mode == AppOpsManager.MODE_ERRORED || mode == AppOpsManager.MODE_IGNORED
        } catch (_: Exception) {
            false
        }
    }

    private fun isAccessibilityBlockedByAdmin(context: Context, dpm: DevicePolicyManager?): Boolean {
        return false
    }

    /**
     * Checks whether the current active AccessibilityService list in AccessibilityManager contains NEXOR.
     */
    fun isAccessibilityListedInManager(context: Context): Boolean {
        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager ?: return false
        val expected = NexorAccessibilityService.componentName(context)
        val flattened = expected.flattenToString()
        val shortName = expected.flattenToShortString()
        return try {
            am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).any { info ->
                val svcInfo = info.resolveInfo?.serviceInfo
                info.id == flattened ||
                    info.id == shortName ||
                    (svcInfo?.packageName == expected.packageName && svcInfo.name == expected.className)
            }
        } catch (_: Exception) {
            false
        }
    }

    // -------------------------------------------------------------------------
    // Safe Intent Builders
    // -------------------------------------------------------------------------

    fun createNotificationListenerSettingsIntent(context: Context): Intent {
        val pm = context.packageManager
        val component = NexorNotificationListenerService.componentName(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val detail = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).apply {
                putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component.flattenToString())
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (detail.resolveActivity(pm) != null) return detail
        }
        val listIntent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (listIntent.resolveActivity(pm) != null) return listIntent
        return createAppInfoSettingsIntent(context)
    }

    fun createAccessibilitySettingsIntent(context: Context): Intent {
        val pm = context.packageManager
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (intent.resolveActivity(pm) != null) return intent
        return createAppInfoSettingsIntent(context)
    }

    fun createAppInfoSettingsIntent(context: Context): Intent {
        val pm = context.packageManager
        val appDetails = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (appDetails.resolveActivity(pm) != null) return appDetails
        return Intent(Settings.ACTION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun createBatteryOptimizationIntent(context: Context): Intent {
        val pm = context.packageManager
        val directRequest = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (directRequest.resolveActivity(pm) != null) return directRequest
        val listSettings = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (listSettings.resolveActivity(pm) != null) return listSettings
        return createAppInfoSettingsIntent(context)
    }

    fun createExactAlarmSettingsIntent(context: Context): Intent {
        val pm = context.packageManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                data = Uri.fromParts("package", context.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (intent.resolveActivity(pm) != null) return intent
        }
        return createAppInfoSettingsIntent(context)
    }

    fun createSettingsIntentForItem(
        context: Context,
        itemId: String,
        dialerRoleManager: DialerRoleManager = DialerRoleManager(context)
    ): Intent {
        return when (itemId) {
            PERM_DEFAULT_DIALER -> dialerRoleManager.createDefaultAppsSettingsIntent()
            PERM_NOTIFICATION_LISTENER -> createNotificationListenerSettingsIntent(context)
            PERM_ACCESSIBILITY -> createAccessibilitySettingsIntent(context)
            PERM_DEVICE_ADMIN -> ScreenControlManager(context).createEnableDeviceAdminIntent()
            PERM_BATTERY_EXEMPTION -> createBatteryOptimizationIntent(context)
            PERM_EXACT_ALARMS -> createExactAlarmSettingsIntent(context)
            else -> createAppInfoSettingsIntent(context)
        }
    }
}
