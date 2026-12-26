package com.focusguard

import android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.media.AudioManager
import android.widget.Button
import android.widget.TextView
import com.focusguard.data.AppDatabase
import com.focusguard.focus.FocusState
import com.focusguard.focus.Limit
import com.focusguard.focus.Limits
import com.focusguard.service.FocusGuardAccessibilityService
import com.focusguard.ui.PauseActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

/** Limits through the real service and screens. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LimitJourneyTest {
    private lateinit var database: AppDatabase
    private val state get() = FocusState.get(app)
    private val limits get() = Limits.get(app)
    private lateinit var service: FocusGuardAccessibilityService

    @Before fun setUp() {
        database = freshDatabase()
        state.setProtection(false)
        // Away from midnight, so that a test never runs across it.
        toNoon()
        service = Robolectric.buildService(FocusGuardAccessibilityService::class.java).create().get()
        service.queryExecutor = java.util.concurrent.Executor { it.run() }
        while (shadowOf(app).nextStartedActivity != null) Unit
    }

    private fun toNoon() {
        val minute = minuteFromNow(0)
        advance(Math.floorMod(12 * 60 - minute, 1440).toLong())
    }

    private fun homes() = shadowOf(service).globalActionsPerformed.count { it == GLOBAL_ACTION_HOME }

    private fun started() = shadowOf(app).nextStartedActivity?.component?.className

    /** The app stays in front, noticed every second. */
    private fun use(name: String, seconds: Int) {
        service.open(name)
        repeat(seconds) {
            ShadowSystemClock.advanceBy(Duration.ofSeconds(1))
            service.open(name)
        }
    }

    @Test fun aLimitWarnsThenSealsTheApp() {
        limits.setLimit("com.video", Limit(minutes = 6))
        use("com.video", 61)
        val notes = shadowOf(app.getSystemService(NotificationManager::class.java))
        assertEquals(1, notes.allNotifications.size)
        assertEquals(0, homes())
        use("com.video", 5 * 60)
        assertTrue(homes() > 0)
        idle(800)
        assertEquals(BlockActivity::class.java.name, started())
    }

    @Test fun aFullLockWinsOverUnusedMinutes() {
        limits.setLimit("com.video", Limit(minutes = 60))
        database.addBlockedApp("com.video")
        state.startSession(10)
        service.open("com.video")
        assertEquals(1, homes())
        assertEquals(0L, limits.usage("com.video").usedMillis)
    }

    @Test fun aCallIsNeverCutOffByALimit() {
        limits.setLimit("com.chat", Limit(minutes = 1))
        use("com.chat", 61)
        val before = homes()
        app.getSystemService(AudioManager::class.java).mode = AudioManager.MODE_IN_COMMUNICATION
        advance(1)
        service.open("com.chat")
        assertEquals(before, homes())
    }

    @Test fun appsThatAreAlwaysOpenIgnoreAnyStoredLimit() {
        listOf("com.android.dialer", "com.android.settings", "com.android.phone").forEach {
            limits.setLimit(it, Limit(minutes = 1, pause = true))
            use(it, 70)
        }
        assertEquals(0, homes())
        assertTrue(started() == null)
    }

    @Test fun emergencyAccessOpensASealedEmergencyAppOnly() {
        limits.setLimit("com.maps", Limit(minutes = 1))
        limits.setLimit("com.video", Limit(minutes = 1))
        emergencyApps("com.maps")
        use("com.maps", 61)
        advance(1)
        use("com.video", 61)
        assertTrue(state.startOverride())
        val before = homes()
        advance(1)
        service.open("com.maps")
        assertEquals(before, homes())
        service.open("com.video")
        assertEquals(before + 1, homes())
    }

    private fun pause(name: String) = Robolectric.buildActivity(
        PauseActivity::class.java,
        Intent().setComponent(ComponentName(app, PauseActivity::class.java))
            .putExtra(PauseActivity.EXTRA_PACKAGE, name)
    ).setup().get()

    @Test fun pauseFirstWaitsTenSecondsAndIsNotRepeatedOnAQuickReturn() {
        limits.setLimit("com.social", Limit(pause = true))
        service.open("com.social")
        assertEquals(PauseActivity::class.java.name, started())
        val screen = pause("com.social")
        val open = screen.findViewById<Button>(R.id.btnPauseOpen)
        assertFalse(open.isEnabled)
        // Robolectric does not run countdown timers, so this one is driven by hand.
        val field = PauseActivity::class.java.getDeclaredField("timer").apply { isAccessible = true }
        val timer = shadowOf(field.get(screen) as android.os.CountDownTimer)
        timer.invokeTick(8_500)
        assertEquals("Open in 9", open.text.toString())
        assertFalse(open.isEnabled)
        timer.invokeFinish()
        assertTrue(open.isEnabled)
        assertEquals(10_000L, PauseActivity.WAIT_MILLIS)
        open.performClick()
        assertEquals(1, limits.usage("com.social").opens)
        advance(0)
        service.open("com.social")
        service.open("com.other")
        ShadowSystemClock.advanceBy(Duration.ofSeconds(20))
        service.open("com.social")
        assertTrue(started() == null)
        service.open("com.other")
        ShadowSystemClock.advanceBy(Duration.ofSeconds(31))
        service.open("com.social")
        assertEquals(PauseActivity::class.java.name, started())
    }

    @Test fun neverMindIsCountedAndOpensNothing() {
        limits.setLimit("com.social", Limit(pause = true))
        val screen = pause("com.social")
        screen.findViewById<Button>(R.id.btnPauseNeverMind).performClick()
        assertEquals(1, database.getDailyStats().neverMinds)
        assertEquals(0, limits.usage("com.social").opens)
        assertTrue(screen.isFinishing)
    }

    @Test fun protectionAlsoCoversASealedApp() {
        state.setProtection(true)
        limits.setLimit("com.video", Limit(minutes = 1))
        assertFalse(state.isProtectingNow())
        use("com.video", 61)
        assertTrue(state.isProtectingNow())
        assertFalse(state.setProtection(false))
    }

    @Test fun theSealedScreenSaysWhatHappened() {
        limits.setLimit("com.video", Limit(minutes = 30))
        val screen = Robolectric.buildActivity(
            BlockActivity::class.java,
            Intent().setComponent(ComponentName(app, BlockActivity::class.java))
                .putExtra("blocked_package", "com.video").putExtra("reason", "SEALED_TIME")
        ).setup().get()
        val text = screen.findViewById<TextView>(R.id.tvBlockedMessage).text.toString()
        assertTrue(text, "You used your 30 minutes. It opens again at midnight." in text)
        assertTrue(text, "Emergency access does not open this app." in text)
    }
}
