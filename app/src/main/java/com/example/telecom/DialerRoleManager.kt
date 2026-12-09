package com.example.telecom

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.telecom.TelecomManager

data class DialerRoleStatus(
    val isRoleAvailable: Boolean = false,
    val isNexorDefaultDialer: Boolean = false,
    val currentDefaultDialerPackage: String? = null
)

/**
 * Manages checking and requesting Android's official Default Phone App role (ROLE_DIALER).
 *
 * Invariants:
 * - Never silently alters the user's default dialer.
 * - Always opens Android's official RoleManager dialog or System Default Apps Settings.
 * - Preserves full ability to revert to the preloaded Phone app at any time.
 */
class DialerRoleManager(private val context: Context) {

    fun getStatus(): DialerRoleStatus {
        val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
        val currentDefaultPkg = try {
            telecomManager?.defaultDialerPackage
        } catch (_: Exception) {
            null
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(Context.ROLE_SERVICE) as? RoleManager
            val available = try {
                roleManager?.isRoleAvailable(RoleManager.ROLE_DIALER) == true
            } catch (_: Exception) {
                false
            }
            val held = try {
                roleManager?.isRoleHeld(RoleManager.ROLE_DIALER) == true
            } catch (_: Exception) {
                currentDefaultPkg == context.packageName
            }
            return DialerRoleStatus(
                isRoleAvailable = available,
                isNexorDefaultDialer = held || currentDefaultPkg == context.packageName,
                currentDefaultDialerPackage = currentDefaultPkg
            )
        }

        return DialerRoleStatus(
            isRoleAvailable = telecomManager != null,
            isNexorDefaultDialer = currentDefaultPkg == context.packageName,
            currentDefaultDialerPackage = currentDefaultPkg
        )
    }

    /**
     * Builds Android's official RoleManager prompt intent (or legacy CHANGE_DEFAULT_DIALER intent on < Android 10).
     * Returns null if the role prompt cannot be created on this device.
     */
    fun createRequestDefaultDialerIntent(): Intent? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(Context.ROLE_SERVICE) as? RoleManager ?: return null
            return try {
                if (roleManager.isRoleAvailable(RoleManager.ROLE_DIALER)) {
                    roleManager.createRequestRoleIntent(RoleManager.ROLE_DIALER)
                } else {
                    null
                }
            } catch (_: Exception) {
                null
            }
        }
        return Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER).apply {
            putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, context.packageName)
        }
    }

    /**
     * Opens Android's official Default Apps settings screen so the user can restore the original Phone app.
     */
    fun createDefaultAppsSettingsIntent(): Intent {
        return Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
