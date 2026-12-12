package com.example.security

import android.app.Activity
import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.util.Log
import com.example.receiver.NexorDeviceAdminReceiver
import com.example.service.NexorAccessibilityService

data class ScreenControlStatus(
    val isInteractive: Boolean,
    val isDeviceLocked: Boolean,
    val isKeyguardSecure: Boolean,
    val accessibilityLockAvailable: Boolean,
    val deviceAdminLockAvailable: Boolean
)

data class ScreenControlOutcome(
    val success: Boolean,
    val message: String,
    val methodUsed: String,
    val needsUserSetupIntent: Intent? = null,
    val requiresForegroundActivityForUnlock: Boolean = false
)

/**
 * Safe, Android-compliant Screen Lock, Wake, and Unlock Assist Manager (Part 5).
 * Strictly respects Android security boundaries:
 * - Never bypasses secure lock screens (PIN/pattern/biometric).
 * - Uses AccessibilityService GLOBAL_ACTION_LOCK_SCREEN (API 28+) or active DeviceAdmin lockNow().
 * - Uses PowerManager/window wake within OS rules.
 * - Uses KeyguardManager.requestDismissKeyguard() to trigger the OS authentication prompt.
 */
class ScreenControlManager(private val context: Context) {
    private val appContext = context.applicationContext
    private val tag = "ScreenControlManager"

    fun getStatus(): ScreenControlStatus {
        val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val km = appContext.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val dpm = appContext.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
        val accAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && NexorAccessibilityService.isServiceEnabled()
        val adminAvailable = try {
            dpm?.isAdminActive(NexorDeviceAdminReceiver.componentName(appContext)) == true
        } catch (_: Exception) {
            false
        }
        return ScreenControlStatus(
            isInteractive = try { pm?.isInteractive ?: true } catch (_: Exception) { true },
            isDeviceLocked = try { km?.isDeviceLocked ?: false } catch (_: Exception) { false },
            isKeyguardSecure = try { km?.isKeyguardSecure ?: false } catch (_: Exception) { false },
            accessibilityLockAvailable = accAvailable,
            deviceAdminLockAvailable = adminAvailable
        )
    }

    fun lockScreen(): ScreenControlOutcome {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && NexorAccessibilityService.isServiceEnabled()) {
            val locked = NexorAccessibilityService.lockScreen()
            if (locked) {
                return ScreenControlOutcome(
                    success = true,
                    message = "Screen locked via NEXOR Accessibility navigation service.",
                    methodUsed = "ACCESSIBILITY_GLOBAL_ACTION_LOCK_SCREEN"
                )
            }
        }

        val dpm = appContext.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
        val adminComponent = NexorDeviceAdminReceiver.componentName(appContext)
        val isAdminActive = try {
            dpm?.isAdminActive(adminComponent) == true
        } catch (_: Exception) {
            false
        }

        if (isAdminActive && dpm != null) {
            return try {
                dpm.lockNow()
                ScreenControlOutcome(
                    success = true,
                    message = "Screen locked via Device Policy Manager.",
                    methodUsed = "DEVICE_ADMIN_LOCK_NOW"
                )
            } catch (e: SecurityException) {
                Log.w(tag, "lockNow security exception: ${e.message}")
                ScreenControlOutcome(
                    success = false,
                    message = "Device Admin lock was blocked by policy: ${e.message}",
                    methodUsed = "DEVICE_ADMIN_BLOCKED"
                )
            }
        }

        val addAdminIntent = createEnableDeviceAdminIntent()
        return ScreenControlOutcome(
            success = false,
            message = "Boss, to lock the screen I need either NEXOR Accessibility enabled or NEXOR Device Admin lock permission. Opening the authorization prompt now.",
            methodUsed = "PERMISSION_REQUIRED",
            needsUserSetupIntent = addAdminIntent
        )
    }

    @Suppress("DEPRECATION")
    fun wakeScreen(): ScreenControlOutcome {
        val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (pm != null && pm.isInteractive) {
            return ScreenControlOutcome(
                success = true,
                message = "The screen is already awake, Boss.",
                methodUsed = "ALREADY_AWAKE"
            )
        }
        return try {
            val wakeLock = pm?.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                "NEXOR:ScreenWake"
            )
            wakeLock?.acquire(4_000L)
            val nowAwake = pm?.isInteractive ?: false
            if (wakeLock?.isHeld == true) {
                wakeLock.release()
            }
            if (nowAwake) {
                ScreenControlOutcome(
                    success = true,
                    message = "Screen woken cleanly, Boss.",
                    methodUsed = "POWER_MANAGER_WAKE_LOCK"
                )
            } else {
                ScreenControlOutcome(
                    success = false,
                    message = "Android restricted background screen wake while the device is in deep sleep.",
                    methodUsed = "OS_WAKE_RESTRICTED"
                )
            }
        } catch (e: Exception) {
            Log.w(tag, "Wake screen failed: ${e.message}")
            ScreenControlOutcome(
                success = false,
                message = "Could not wake the screen due to Android power restrictions (${e.message ?: "unknown"}).",
                methodUsed = "WAKE_FAILED"
            )
        }
    }

    /**
     * Initiates Android's official Keyguard dismissal / secure unlock prompt (PIN, pattern, or biometric).
     * Never bypasses device security.
     */
    fun requestUnlockAssist(
        activity: Activity?,
        onDismissOutcome: ((Boolean, String) -> Unit)? = null
    ): ScreenControlOutcome {
        val km = appContext.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (km == null) {
            return ScreenControlOutcome(
                success = false,
                message = "KeyguardManager is unavailable on this device.",
                methodUsed = "KEYGUARD_UNAVAILABLE"
            )
        }
        if (!km.isKeyguardLocked) {
            return ScreenControlOutcome(
                success = true,
                message = "Device is already unlocked, Boss.",
                methodUsed = "ALREADY_UNLOCKED"
            )
        }
        if (activity == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            val wakeResult = wakeScreen()
            return ScreenControlOutcome(
                success = false,
                message = if (km.isKeyguardSecure) {
                    "For security, Android requires you to confirm your PIN, pattern, or fingerprint on the lock screen to unlock. ${wakeResult.message}"
                } else {
                    "Please swipe on the lock screen or open NEXOR on screen to dismiss the lock."
                },
                methodUsed = "OS_KEYGUARD_USER_CONFIRMATION_REQUIRED",
                requiresForegroundActivityForUnlock = true
            )
        }

        return try {
            wakeScreen()
            km.requestDismissKeyguard(
                activity,
                object : KeyguardManager.KeyguardDismissCallback() {
                    override fun onDismissSucceeded() {
                        onDismissOutcome?.invoke(true, "Device unlocked cleanly via Android OS verification, Boss.")
                    }

                    override fun onDismissCancelled() {
                        onDismissOutcome?.invoke(false, "Unlock cancelled on the lock screen, Boss.")
                    }

                    override fun onDismissError() {
                        onDismissOutcome?.invoke(false, "Android could not dismiss the lock screen right now.")
                    }
                }
            )
            ScreenControlOutcome(
                success = true,
                message = if (km.isKeyguardSecure) {
                    "Prompted Android's secure lock screen so you can verify with biometric or PIN, Boss."
                } else {
                    "Requested Android keyguard dismissal, Boss."
                },
                methodUsed = "KEYGUARD_REQUEST_DISMISS"
            )
        } catch (e: Exception) {
            ScreenControlOutcome(
                success = false,
                message = "Unlock prompt could not start (${e.message ?: "error"}). Please authenticate on the lock screen.",
                methodUsed = "KEYGUARD_DISMISS_ERROR"
            )
        }
    }

    fun createEnableDeviceAdminIntent(): Intent =
        Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, NexorDeviceAdminReceiver.componentName(appContext))
            putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "Allows NEXOR to lock your screen immediately when you ask."
            )
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
}
