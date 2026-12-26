package com.joseantony.seastone

import android.app.AppOpsManager
import android.os.Process
import com.joseantony.seastone.focus.FocusState
import com.joseantony.seastone.service.SeastoneAccessibilityService
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The monitor service rests while the accessibility service is watching. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MonitorTest {
    @Before fun setUp() {
        freshDatabase()
        shadowOf(app.getSystemService(AppOpsManager::class.java)).setMode(
            AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName, AppOpsManager.MODE_ALLOWED
        )
        FocusState.get(app).startSession(10)
    }

    private fun connected(value: Boolean) = SeastoneAccessibilityService::class.java
        .getDeclaredField("isConnected").apply { isAccessible = true }.set(null, value)

    @Test fun itRestsUntilTheAccessibilityServiceGoes() {
        connected(true)
        val monitor = Robolectric.buildService(AppMonitorService::class.java).create().startCommand(0, 1).get()
        idle(100)
        FocusState.get(app).stopSession()
        // Resting: it does not look for another 30 seconds.
        idle(5_000)
        assertEquals(false, shadowOf(monitor).isStoppedBySelf)
        connected(false)
        AppMonitorService.takeOver()
        idle(10)
        assertEquals(true, shadowOf(monitor).isStoppedBySelf)
    }
}
