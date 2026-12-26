package com.joseantony.seastone

import android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME
import android.content.Context
import android.content.Intent
import com.joseantony.seastone.data.AppDatabase
import com.joseantony.seastone.focus.Limits
import com.joseantony.seastone.focus.Seals
import com.joseantony.seastone.focus.Shut
import com.joseantony.seastone.focus.TimeSource
import com.joseantony.seastone.data.models.BlockedAttempt
import com.joseantony.seastone.focus.FocusState
import com.joseantony.seastone.service.SeastoneAccessibilityService
import com.joseantony.seastone.ui.EmergencyOverrideActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Whole journeys through the real components. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class JourneyTest {
    private val state get() = FocusState.get(app)
    private val launcher = "com.google.android.apps.nexuslauncher"

    private fun newService() =
        Robolectric.buildService(SeastoneAccessibilityService::class.java).create().get()
            .also { it.queryExecutor = java.util.concurrent.Executor { task -> task.run() } }

    private fun SeastoneAccessibilityService.tryOpening(name: String, times: Int) = repeat(times) {
        open(name)
        open(launcher)
    }

    private fun emergencyAccess() {
        val screen = Robolectric.buildActivity(EmergencyOverrideActivity::class.java).setup().get()
        screen.javaClass.getDeclaredMethod("performEmergencyOverride")
            .apply { isAccessible = true }.invoke(screen)
    }

    private fun attempts(database: AppDatabase) = database.getTotalBlockedAttempts()

    @Test fun sealAllFromStartToEnd() {
        val database = freshDatabase()
        install("com.bad")
        database.addBlockedApp("com.bad")
        emergencyApps("com.bad")
        state.setProtection(false)
        val main = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        main.javaClass.getDeclaredMethod("sealAll").apply { isAccessible = true }.invoke(main)
        val service = newService()

        service.tryOpening("com.bad", 3)
        assertEquals(3, attempts(database))
        assertEquals(List(3) { GLOBAL_ACTION_HOME }, shadowOf(service).globalActionsPerformed)

        emergencyAccess()
        service.tryOpening("com.bad", 2)
        assertEquals("paused", 3, attempts(database))

        advance(31)
        service.tryOpening("com.bad", 1)
        assertEquals("resumed", 4, attempts(database))

        advance(24 * 60)
        service.tryOpening("com.bad", 1)
        assertEquals("a seal has no end", 5, attempts(database))

        Seals.get(app).unseal("com.bad")
        advance(24 * 60)
        service.tryOpening("com.bad", 1)
        assertEquals("unsealed at midnight", 5, attempts(database))
        database.removeBlockedApp("com.bad")
        assertTrue(database.getBlockedApps().isEmpty())
    }

    @Test fun aWholeNightWithARebootThenTheNextNight() {
        freshDatabase()
        emergencyApps("com.game")
        state.setProtection(false)
        state.setNightSchedule(minuteFromNow(60), minuteFromNow(13 * 60))
        state.setNightEnabled(true)

        fun screenCovers(service: SeastoneAccessibilityService): Boolean {
            val application = shadowOf(app)
            while (application.nextStartedActivity != null) Unit
            service.open("com.game")
            val started = application.nextStartedActivity?.component?.className
            idle(3100) // let the check on the launch run out
            return started == NightLockActivity::class.java.name
        }

        val evening = newService()
        assertFalse("before the start", screenCovers(evening))
        advance(61)
        assertTrue("after the start", screenCovers(evening))

        advance(3 * 60) // the middle of the night: reboot
        evening.onDestroy()
        freshDatabase()
        ResetReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        val rebooted = newService()
        assertTrue("after the reboot", screenCovers(rebooted))

        emergencyAccess()
        assertFalse("paused", screenCovers(rebooted))
        advance(31)
        assertTrue("resumed", screenCovers(rebooted))
        assertEquals(1, AppDatabase.getInstance(app).getDailyStats().emergencyOverrides)

        advance(9 * 60)
        assertFalse("morning", screenCovers(rebooted))
        advance(12 * 60)
        assertTrue("the next night", screenCovers(rebooted))
    }

    /** What version 1.0 had stored, with "Seal all" ending [endsIn] from now. */
    private fun storeVersion10(endsIn: Long) {
        fun prefs(name: String) = app.getSharedPreferences(name, Context.MODE_PRIVATE).edit()
        // The app's clock, which in a test is not the computer's.
        val end = TimeSource.System.now() + endsIn
        prefs(MainActivity.PREFS_NAME)
            .putLong("focus_end_at", end).putLong("last_lock_end_at", end)
            .putInt("reset_hour", 22).putInt("reset_minute", 0)
            .putBoolean("night_enabled", false).putInt("night_start_minute", 23 * 60)
            .commit()
        prefs("SeastoneDatabase")
            .putStringSet("blocked_apps", setOf("com.bad"))
            .putInt("total_blocked_attempts", 7)
            .putString("attempts_2026-1-5", BlockedAttempt.toJsonList(listOf(BlockedAttempt(1L, "com.bad", "Bad"))))
            .commit()
        prefs("SeastoneLimits")
            .putString("limit:com.video", "30||false")
            .putStringSet("emergency_apps", setOf("com.maps"))
            .putBoolean("setup_finished", true)
            .commit()
    }

    private fun assertKept(database: AppDatabase) {
        assertEquals(setOf("com.bad"), database.getBlockedApps())
        assertEquals(30, Limits.get(app).limitFor("com.video")!!.minutes)
        assertEquals(setOf("com.maps"), Limits.get(app).emergencyApps())
        assertEquals(23 * 60, state.nightStartMinute)
        assertEquals(1, database.getDailyStats("2026-1-5").blockedAttempts)
    }

    @Test fun updatingFromVersion10DuringSealAllSealsTheApps() {
        storeVersion10(60 * 60_000L)
        val database = freshDatabase()

        ResetReceiver().onReceive(app, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))

        for (name in listOf("com.bad", "com.video")) {
            assertEquals(Shut.Why.SEALED, Seals.get(app).shut(name)!!.why)
            assertEquals("no undo", 0, Seals.get(app).undoSeconds(name))
        }
        assertKept(database)
        // Unsealed, then the next start must not seal it again.
        Seals.get(app).unseal("com.bad")
        advance(25 * 60)
        freshDatabase()
        assertNull(Seals.get(app).shut("com.bad"))
    }

    @Test fun updatingFromVersion10AfterSealAllEndedOnlyCleansUp() {
        storeVersion10(-60 * 60_000L)
        val database = freshDatabase()

        ResetReceiver().onReceive(app, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))

        assertTrue(Seals.get(app).apps().isEmpty())
        assertFalse(app.getSharedPreferences(MainActivity.PREFS_NAME, Context.MODE_PRIVATE).contains("focus_end_at"))
        assertKept(database)
    }

}
