package com.joseantony.seastone

import android.accessibilityservice.AccessibilityService
import android.app.AlarmManager
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.os.Process
import android.view.View
import android.view.accessibility.AccessibilityEvent
import com.joseantony.seastone.data.AppDatabase
import com.joseantony.seastone.service.SeastoneAccessibilityService
import com.joseantony.seastone.ui.EmergencyOverrideActivity
import com.joseantony.seastone.ui.SessionActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

/** End to end through the real components: window events in, blocking out. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BlockingTest {
    @get:org.junit.Rule val compose = androidx.compose.ui.test.junit4.createEmptyComposeRule()

    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val prefs get() = context.getSharedPreferences(MainActivity.PREFS_NAME, Context.MODE_PRIVATE)
    private lateinit var database: AppDatabase
    private lateinit var service: SeastoneAccessibilityService

    @Before fun setUp() {
        AppDatabase::class.java.getDeclaredField("instance").apply { isAccessible = true; set(null, null) }
        database = AppDatabase.getInstance(context)
        database.addBlockedApp(BAD)
        com.joseantony.seastone.focus.FocusState.get(context).setProtection(false)
        service = Robolectric.buildService(SeastoneAccessibilityService::class.java).create().get()
            .also { it.queryExecutor = java.util.concurrent.Executor { task -> task.run() } }
        // Version 1.1 kept these in fields; lets the same tests run against it.
        for ((name, value) in listOf("prefs" to prefs, "database" to database)) {
            runCatching {
                service.javaClass.getDeclaredField(name).apply { isAccessible = true; set(service, value) }
            }
        }
        open(LAUNCHER)
    }

    private fun open(packageName: String) {
        @Suppress("DEPRECATION")
        val event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
        event.packageName = packageName
        service.onAccessibilityEvent(event)
    }

    private val attempts get() = database.getTotalBlockedAttempts()

    private fun advanceMinutes(minutes: Long) = ShadowSystemClock.advanceBy(Duration.ofMinutes(minutes))

    private fun call(target: Any, method: String) =
        target.javaClass.getDeclaredMethod(method).apply { isAccessible = true }.invoke(target)

    private fun startFocus(resetHour: Int = 0, resetMinute: Int = 0) {
        prefs.edit().putInt(MainActivity.KEY_RESET_HOUR, resetHour)
            .putInt(MainActivity.KEY_RESET_MINUTE, resetMinute).commit()
        call(Robolectric.buildActivity(MainActivity::class.java).setup().get(), "startFocusMode")
    }

    @Test fun everyOpeningIsBlocked() {
        startFocus()
        repeat(3) {
            open(BAD)
            open(LAUNCHER)
        }
        assertEquals(3, attempts)
        assertEquals(
            List(3) { AccessibilityService.GLOBAL_ACTION_HOME },
            shadowOf(service).globalActionsPerformed
        )
    }

    @Test fun oneOpeningWithSeveralWindowsIsCountedOnce() {
        startFocus()
        repeat(4) { open(BAD) }
        assertEquals(1, attempts)
    }

    @Test fun focusStartedBeforeTheResetTimeBlocksAtOnce() {
        startFocus(23, 59)
        open(BAD)
        assertEquals(1, attempts)
    }

    @Test fun startingFocusSchedulesItsEnd() {
        startFocus()
        val alarms = context.getSystemService(AlarmManager::class.java)
        assertFalse(shadowOf(alarms).scheduledAlarms.isEmpty())
    }

    @Test fun timedSessionBlocksUntilItsEnd() {
        Robolectric.buildActivity(SessionActivity::class.java).setup()
        compose.tap("btnQuick25")
        open(BAD)
        assertEquals(1, attempts)

        advanceMinutes(26)
        open(LAUNCHER)
        open(BAD)
        assertEquals(1, attempts)
    }

    @Test fun emergencyOverridePausesThenBlockingResumes() {
        emergencyApps(BAD)
        startFocus()
        val application = shadowOf(RuntimeEnvironment.getApplication())
        while (application.nextStoppedService != null) Unit
        call(Robolectric.buildActivity(EmergencyOverrideActivity::class.java).setup().get(), "performEmergencyOverride")
        assertNull("monitor service must keep running", application.nextStoppedService)
        open(BAD)
        assertEquals(0, attempts)

        advanceMinutes(31)
        open(LAUNCHER)
        open(BAD)
        assertEquals(1, attempts)
    }

    @Test fun rebootKeepsTheLock() {
        startFocus()
        ResetReceiver().onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))
        open(BAD)
        assertEquals(1, attempts)
    }

    @Test fun monitorServiceGoesForegroundEvenWithoutUsageAccess() {
        shadowOf(context.getSystemService(AppOpsManager::class.java)).setMode(
            AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName,
            AppOpsManager.MODE_IGNORED
        )
        val monitor = Robolectric.buildService(AppMonitorService::class.java).create().startCommand(0, 1).get()
        assertNotNull(shadowOf(monitor).lastForegroundNotification)
    }

    private companion object {
        const val BAD = "com.bad"
        const val LAUNCHER = "com.google.android.apps.nexuslauncher"
    }
}
