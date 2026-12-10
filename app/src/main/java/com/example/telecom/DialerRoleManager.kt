package com.example.telecom

import android.Manifest
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.UserManager
import android.provider.Settings
import android.telecom.TelecomManager
import com.example.service.NexorInCallService

data class DialerRoleStatus(
    val isRoleAvailable: Boolean = false,
    val isNexorDefaultDialer: Boolean = false,
    val currentDefaultDialerPackage: String? = null,
    val isDialerEligible: Boolean = true,
    val isRestrictedOrUnavailable: Boolean = false,
    val unavailableReason: String? = null,
    val roleLostToOtherDialer: Boolean = false
)

/**
 * Manages checking and requesting Android's official Default Phone App role (ROLE_DIALER).
 *
 * Invariants:
 * - Never persists fake permission state; always queries RoleManager & TelecomManager live.
 * - Verifies DialerActivity (ACTION_DIAL + tel:) & NexorInCallService (BIND_INCALL_SERVICE) eligibility.
 * - Never silently alters the user's default dialer.
 * - Always opens Android's official RoleManager dialog or System Default Apps Settings.
 * - Preserves full ability to revert to the preloaded Phone app at any time.
 */
class DialerRoleManager(private val context: Context) {

    @Volatile
    private var observedHeldInSession: Boolean = false

    fun isDialerEligible(): Boolean {
        val pm = context.packageManager
        val pkg = context.packageName

        val baseDialIntent = Intent(Intent.ACTION_DIAL).apply { `package` = pkg }
        val telDialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:+15550100")).apply { `package` = pkg }
        val hasBaseDial = pm.queryIntentActivities(baseDialIntent, PackageManager.MATCH_DEFAULT_ONLY).isNotEmpty()
        val hasTelDial = pm.queryIntentActivities(telDialIntent, PackageManager.MATCH_DEFAULT_ONLY).isNotEmpty()

        val inCallComponent = ComponentName(context, NexorInCallService::class.java)
        val inCallInfo = try {
            pm.getServiceInfo(inCallComponent, 0)
        } catch (_: Exception) {
            null
        }
        val inCallValid = inCallInfo != null &&
            inCallInfo.enabled &&
            inCallInfo.exported &&
            inCallInfo.permission == Manifest.permission.BIND_INCALL_SERVICE

        return hasBaseDial && hasTelDial && inCallValid
    }

    fun getStatus(): DialerRoleStatus {
        val appContext = context.applicationContext
        val eligible = isDialerEligible()
        val telecomManager = appContext.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
        val userManager = appContext.getSystemService(Context.USER_SERVICE) as? UserManager
        val defaultAppsRestricted = try {
            userManager?.hasUserRestriction(UserManager.DISALLOW_CONFIG_DEFAULT_APPS) == true
        } catch (_: Exception) {
            false
        }

        val currentDefaultPkg = try {
            telecomManager?.defaultDialerPackage
        } catch (_: Exception) {
            null
        }

        var roleAvailable = telecomManager != null
        var isHeld = false
        var unavailableReason: String? = null

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = appContext.getSystemService(Context.ROLE_SERVICE) as? RoleManager
            if (roleManager == null) {
                roleAvailable = false
                unavailableReason = "Android RoleManager service is unavailable on this device."
            } else {
                roleAvailable = try {
                    roleManager.isRoleAvailable(RoleManager.ROLE_DIALER)
                } catch (_: Exception) {
                    false
                }
                val roleHeld = try {
                    roleManager.isRoleHeld(RoleManager.ROLE_DIALER)
                } catch (_: Exception) {
                    currentDefaultPkg == appContext.packageName
                }
                // RoleManager.isRoleHeld is authoritative on Android 10+; cross-check TelecomManager
                isHeld = if (roleAvailable) {
                    roleHeld && (currentDefaultPkg == null || currentDefaultPkg == appContext.packageName)
                } else {
                    false
                }
                if (!roleAvailable) {
                    unavailableReason = "Default Phone Role (ROLE_DIALER) is unavailable on this profile/device."
                }
            }
        } else {
            isHeld = currentDefaultPkg == appContext.packageName
            if (telecomManager == null) {
                unavailableReason = "TelecomManager service is unavailable on this device."
            }
        }

        if (!eligible) {
            unavailableReason = "NEXOR dialer components (ACTION_DIAL or InCallService) are disabled or missing."
        } else if (defaultAppsRestricted) {
            unavailableReason = "Device policy restricts changing default applications (DISALLOW_CONFIG_DEFAULT_APPS)."
        }

        val restrictedOrUnavailable = !roleAvailable || !eligible || defaultAppsRestricted

        if (isHeld) {
            observedHeldInSession = true
        }
        val roleLostToOther = observedHeldInSession && !isHeld &&
            (!currentDefaultPkg.isNullOrBlank() && currentDefaultPkg != appContext.packageName)

        return DialerRoleStatus(
            isRoleAvailable = roleAvailable,
            isNexorDefaultDialer = isHeld,
            currentDefaultDialerPackage = currentDefaultPkg,
            isDialerEligible = eligible,
            isRestrictedOrUnavailable = restrictedOrUnavailable,
            unavailableReason = unavailableReason,
            roleLostToOtherDialer = roleLostToOther
        )
    }

    /**
     * Builds Android's official RoleManager prompt intent (or legacy CHANGE_DEFAULT_DIALER intent on < Android 10).
     * Verifies activity resolution so callers never crash on OEM builds without a role handler.
     */
    fun createRequestDefaultDialerIntent(): Intent? {
        if (!isDialerEligible()) return null
        val pm = context.packageManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(Context.ROLE_SERVICE) as? RoleManager ?: return null
            return try {
                if (!roleManager.isRoleAvailable(RoleManager.ROLE_DIALER)) {
                    null
                } else {
                    val intent = roleManager.createRequestRoleIntent(RoleManager.ROLE_DIALER)
                    if (intent.resolveActivity(pm) != null) intent else null
                }
            } catch (_: Exception) {
                null
            }
        }

        val legacy = Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER).apply {
            putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, context.packageName)
        }
        return if (legacy.resolveActivity(pm) != null) legacy else null
    }

    /**
     * Opens Android's official Default Apps settings screen so the user can select or restore the Phone app.
     */
    fun createDefaultAppsSettingsIntent(): Intent {
        return Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
