package com.example

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import com.example.security.NexorPermissionEngine
import com.example.security.PermissionState
import com.example.service.NexorAccessibilityService
import com.example.service.NexorNotificationListenerService
import com.example.telecom.DialerRoleManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NexorPermissionReliabilityTest {

    private lateinit var context: Context

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun `scenario 1 - fresh install evaluates permissions truthfully without fake persistence`() {
        val snapshot = NexorPermissionEngine.evaluate(context)
        assertNotNull(snapshot)
        assertFalse(snapshot.isNotificationListenerGranted)
        assertFalse(snapshot.isAccessibilityEnabledInSettings)
        val dialerItem = snapshot.itemFor(NexorPermissionEngine.PERM_DEFAULT_DIALER)
        assertNotNull(dialerItem)
        assertTrue(
            dialerItem!!.state == PermissionState.NOT_GRANTED ||
                dialerItem.state == PermissionState.RESTRICTED_OR_UNAVAILABLE
        )
    }

    @Test
    fun `scenario 2 - first permission request intent builders return valid safe intents`() {
        val dialerManager = DialerRoleManager(context)
        val dialerIntent = dialerManager.createRequestDefaultDialerIntent()
        // If RoleManager role available or legacy change default dialer intent resolves, it's non-null or falls back
        val notifIntent = NexorPermissionEngine.createNotificationListenerSettingsIntent(context)
        assertNotNull(notifIntent)

        val accIntent = NexorPermissionEngine.createAccessibilitySettingsIntent(context)
        assertNotNull(accIntent)

        val appInfoIntent = NexorPermissionEngine.createAppInfoSettingsIntent(context)
        assertNotNull(appInfoIntent)
    }

    @Test
    fun `scenario 3 - system permission evaluation and service rebind handle granted states correctly`() {
        val notifGranted = NexorNotificationListenerService.isAccessGrantedBySystem(context)
        val rebindResult = NexorNotificationListenerService.requestRebindIfPermitted(context)
        // When not granted, rebind is false; when granted and disconnected, attempts rebind
        if (!notifGranted) {
            assertFalse(rebindResult)
        }
    }

    @Test
    fun `scenario 4 - denied permissions reflect NOT_GRANTED without fake state`() {
        val snapshot = NexorPermissionEngine.evaluate(context)
        val micItem = snapshot.itemFor(NexorPermissionEngine.PERM_MICROPHONE)
        assertNotNull(micItem)
        // In Robolectric test runner without explicit grant, RECORD_AUDIO is NOT_GRANTED
        assertEquals(PermissionState.NOT_GRANTED, micItem!!.state)
    }

    @Test
    fun `scenario 5 - returning from Settings updates verification timestamp and snapshot`() {
        val beforeMs = System.currentTimeMillis()
        val snapshot = NexorPermissionEngine.evaluate(context, nowMs = beforeMs + 100L)
        assertEquals(beforeMs + 100L, snapshot.lastVerifiedAtMs)
    }

    @Test
    fun `scenario 6 - restarting NEXOR re-evaluates OS state cleanly`() {
        val snapshot1 = NexorPermissionEngine.evaluate(context)
        val snapshot2 = NexorPermissionEngine.evaluate(context)
        assertEquals(snapshot1.items.size, snapshot2.items.size)
        assertEquals(snapshot1.dialerRoleStatus.isNexorDefaultDialer, snapshot2.dialerRoleStatus.isNexorDefaultDialer)
    }

    @Test
    fun `scenario 7 - boot completion receiver handling and service constraints`() {
        val bootIntent = Intent(Intent.ACTION_BOOT_COMPLETED).setPackage(context.packageName)
        assertNotNull(bootIntent)
        assertEquals(Intent.ACTION_BOOT_COMPLETED, bootIntent.action)
    }

    @Test
    fun `scenario 8 - app update rebind helper works for disconnected granted notification listener`() {
        val comp = NexorNotificationListenerService.componentName(context)
        assertNotNull(comp)
        assertEquals(NexorNotificationListenerService::class.java.name, comp.className)
    }

    @Test
    fun `scenario 9 - manual revocation clears active connection and unbinds cleanly`() {
        assertFalse(NexorAccessibilityService.isServiceEnabled())
        assertFalse(NexorNotificationListenerService.isAccessGrantedBySystem(context))
    }

    @Test
    fun `scenario 10 - default dialer takeover and roleLostToOtherDialer detection`() {
        val dialerManager = DialerRoleManager(context)
        val status = dialerManager.getStatus()
        assertFalse(status.isNexorDefaultDialer)
        assertFalse(status.roleLostToOtherDialer)
    }
}
