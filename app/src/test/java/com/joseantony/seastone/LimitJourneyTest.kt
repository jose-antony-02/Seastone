package com.joseantony.seastone

import android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME
import com.joseantony.seastone.focus.Verdict
import com.joseantony.seastone.focus.DeviceSignals
import com.joseantony.seastone.focus.TimeSource
import com.joseantony.seastone.focus.Blocker
import android.provider.AlarmClock
import android.content.IntentFilter
import android.os.SystemClock
import android.content.Context
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.media.AudioManager
import com.joseantony.seastone.data.AppDatabase
import com.joseantony.seastone.focus.FocusState
import com.joseantony.seastone.focus.Limit
import com.joseantony.seastone.focus.Limits
import com.joseantony.seastone.service.SeastoneAccessibilityService
import com.joseantony.seastone.ui.PauseActivity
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
    @get:Rule val compose = createEmptyComposeRule()

    private lateinit var database: AppDatabase
    private val state get() = FocusState.get(app)
    private val limits get() = Limits.get(app)
    private lateinit var service: SeastoneAccessibilityService

    @Before fun setUp() {
        database = freshDatabase()
        state.setProtection(false)
        // Away from midnight, so that a test never runs across it.
        toNoon()
        service = Robolectric.buildService(SeastoneAccessibilityService::class.java).create().get()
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

    @Test fun theWarningSaysTheMinutesReallyLeft() {
        limits.setLimit("com.video", Limit(minutes = 1))
        use("com.video", 2)
        val notes = shadowOf(app.getSystemService(NotificationManager::class.java))
        assertEquals(
            "1 minute left",
            notes.allNotifications.single().extras.getString(Notification.EXTRA_TITLE)
        )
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
        app.getSystemService(AudioManager::class.java).mode = AudioManager.MODE_RINGTONE
        advance(1)
        service.open("com.chat")
        assertEquals(before, homes())
    }

    @Test fun anOrdinaryPhoneCallDoesNotOpenASealedApp() {
        limits.setLimit("com.chat", Limit(minutes = 1))
        use("com.chat", 61)
        val before = homes()
        app.getSystemService(AudioManager::class.java).mode = AudioManager.MODE_IN_CALL
        advance(1)
        service.open("com.chat")
        assertEquals(before + 1, homes())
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
        val open = compose.onNodeWithTag("btnPauseOpen")
        open.assertIsNotEnabled()
        // Robolectric does not run countdown timers, so this one is driven by hand.
        val field = PauseActivity::class.java.getDeclaredField("timer").apply { isAccessible = true }
        val timer = shadowOf(field.get(screen) as android.os.CountDownTimer)
        timer.invokeTick(8_500)
        open.assertTextEquals("Open in 9 seconds").assertIsNotEnabled()
        timer.invokeFinish()
        open.assertIsEnabled()
        assertEquals(10_000L, PauseActivity.WAIT_MILLIS)
        compose.tap("btnPauseOpen")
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
        compose.tap("btnPauseNeverMind")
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

    @Test fun aKeyboardOrTheShadeDoesNotEndAVisit() {
        limits.setLimit("com.video", Limit(opens = 1))
        use("com.video", 10)
        repeat(4) {
            ShadowSystemClock.advanceBy(Duration.ofSeconds(10))
            service.open("com.android.systemui")
            service.open("android")
            service.open("com.video")
        }
        assertEquals(0, homes())
        assertEquals(1, limits.usage("com.video").opens)
    }

    @Test fun aDarkScreenIsNotUse() {
        limits.setLimit("com.video", Limit(minutes = 60))
        use("com.video", 10)
        // The receiver the service registers for the screen going off.
        val field = SeastoneAccessibilityService::class.java.getDeclaredField("screenOffReceiver")
            .apply { isAccessible = true }
        (field.get(service) as BroadcastReceiver).onReceive(app, Intent(Intent.ACTION_SCREEN_OFF))
        ShadowSystemClock.advanceBy(Duration.ofMinutes(20))
        service.open("com.video")
        val used = limits.usage("com.video").usedMillis
        assertTrue("$used", used in 9_000..12_000)
    }

    @Test fun aRingingAlarmCanBeSwitchedOffInASealedClock() {
        val clock = ComponentName("com.clock", "com.clock.Alarms")
        val packages = shadowOf(app.packageManager)
        packages.addActivityIfNotPresent(clock)
        packages.addIntentFilterForActivity(clock, IntentFilter(AlarmClock.ACTION_SHOW_ALARMS).apply {
            addCategory(Intent.CATEGORY_DEFAULT)
        })
        limits.setLimit("com.clock", Limit(minutes = 1))
        use("com.clock", 61)
        assertEquals(Verdict.SEALED_TIME, Blocker.verdict(app, state, "com.clock"))
        val alarms = app.getSystemService(AlarmManager::class.java)
        val show = PendingIntent.getActivity(app, 0, Intent(), PendingIntent.FLAG_IMMUTABLE)
        alarms.setAlarmClock(AlarmManager.AlarmClockInfo(TimeSource.System.now() + 60_000, show), show)
        DeviceSignals.alarmRinging(app)
        advance(2)
        assertEquals(Verdict.ALLOW, Blocker.verdict(app, state, "com.clock"))
    }

    @Test fun damagedLimitDataLetsTheAppOpen() {
        app.getSharedPreferences(Limits.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString("limit:com.video", "nonsense").commit()
        service.open("com.video")
        assertEquals(0, homes())
    }

    /** A link opens an app: one event arrives before the window is the app's. */
    @Test fun aSealedAppOpenedByALinkClosesWithinTwoSeconds() {
        limits.setLimit("com.web", Limit(minutes = 1))
        use("com.web", 61)
        service.open("com.home")
        val before = homes()
        val arrives = SystemClock.elapsedRealtime() + 1_200
        service.readActivePackage = {
            if (SystemClock.elapsedRealtime() < arrives) "com.home" else "com.web"
        }
        service.open("com.web")
        idle(2_100)
        assertEquals(before + 1, homes())
    }

    @Test fun anAppThatOpensWithNoEventIsSeenWithinTwoSeconds() {
        limits.setLimit("com.web", Limit(minutes = 1))
        use("com.web", 61)
        service.open("com.home")
        val before = homes()
        var front = "com.home"
        service.readActivePackage = { front }
        val field = SeastoneAccessibilityService::class.java.getDeclaredField("tick")
            .apply { isAccessible = true }
        (field.get(service) as Runnable).run()
        idle(3_000)
        front = "com.web"
        idle(2_100)
        assertTrue(homes() > before)
    }

    @Test fun theSealedScreenSaysWhatHappened() {
        limits.setLimit("com.video", Limit(minutes = 30))
        Robolectric.buildActivity(
            BlockActivity::class.java,
            Intent().setComponent(ComponentName(app, BlockActivity::class.java))
                .putExtra("blocked_package", "com.video").putExtra("reason", "SEALED_TIME")
        ).setup().get()
        compose.onNodeWithText("COM.VIDEO HAS NO POWER UNTIL MIDNIGHT").assertExists()
        compose.onNodeWithText("You used all 30 minutes today.").assertExists()
        compose.onNodeWithText("No emergency access for this app").assertExists()
    }

    // --- a seal and apps that have a limit but are no longer picked ---

    private fun verdict(name: String) = Blocker.verdict(app, state, name)

    @Test fun sealAllAlsoSealsAnAppThatOnlyHasALimit() {
        limits.setLimit("com.video", Limit(minutes = 30))
        assertEquals(Verdict.ALLOW, verdict("com.video"))
        sealAll()
        assertEquals(Verdict.LOCKED, verdict("com.video"))
        assertEquals(Verdict.ALLOW, verdict("com.other"))
        use("com.video", 1)
        assertTrue(homes() > 0)
    }

    @Test fun aShortSealAlsoSealsAnAppThatOnlyHasALimit() {
        limits.setLimit("com.video", Limit(pause = true))
        state.startSession(15)
        assertEquals(Verdict.LOCKED, verdict("com.video"))
    }

    @Test fun emergencyAndAlwaysOpenAppsStayOpenWhateverTheirLimit() {
        emergencyApps("com.maps")
        limits.setLimit("com.maps", Limit(minutes = 30))
        limits.setLimit("com.android.dialer", Limit(minutes = 30))
        sealAll()
        assertEquals(Verdict.LOCKED, verdict("com.maps"))
        assertEquals(Verdict.ALLOW, verdict("com.android.dialer"))
        state.startOverride()
        assertEquals(Verdict.ALLOW, verdict("com.maps"))
    }

    @Test fun aSealFailsOpenForAnAppWhoseLimitCannotBeRead() {
        app.getSharedPreferences(Limits.PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString("limit:com.video", "broken").commit()
        database.addBlockedApp("com.bad")
        state.startSession(15)
        assertEquals(Verdict.ALLOW, verdict("com.video"))
        assertEquals(Verdict.LOCKED, verdict("com.bad"))
    }

    @Test fun theSealedScreenListsAnAppThatOnlyHasALimit() {
        install("com.video", "Videos")
        grantRequiredPermissions()
        limits.setLimit("com.video", Limit(minutes = 30))
        state.startSession(15)
        Robolectric.buildActivity(MainActivity::class.java).setup()
        compose.onNodeWithText("Videos").assertExists()
    }

    @Test fun duringEmergencyAccessTheHomeScreenSaysWhatIsOpen() {
        install("com.maps", "Maps")
        install("com.video", "Videos")
        install("com.bad", "Games")
        grantRequiredPermissions()
        emergencyApps("com.maps")
        // Used up, so it would read "Sealed" without emergency access.
        limits.setLimit("com.maps", Limit(opens = 1))
        use("com.maps", 2)
        service.open("com.other")
        advance(2)
        limits.setLimit("com.video", Limit(minutes = 30))
        database.addBlockedApp("com.bad")
        sealAll()
        assertTrue(state.startOverride())
        // Without Usage access the headline counts the stones.
        shadowOf(app.getSystemService(android.app.AppOpsManager::class.java)).setMode(
            android.app.AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(),
            app.packageName, android.app.AppOpsManager.MODE_IGNORED
        )
        Robolectric.buildActivity(MainActivity::class.java).setup()
        stoneSays("com.maps", "Open now")
        stoneSays("com.video", "Sealed")
        stoneSays("com.bad", "Sealed")
        compose.onNodeWithText("1 AWAKE\n2 SEALED").assertExists()
    }

    @Test fun anOpenAppWithSetTimesSaysWhenItSeals() {
        val today = java.time.Instant.ofEpochMilli(state.now()).atZone(java.time.ZoneId.systemDefault()).dayOfWeek
        val inThreeDays = today.plus(3)
        com.joseantony.seastone.focus.Seals.get(app).apply {
            setTimes("com.video", com.joseantony.seastone.focus.SetTimes(21 * 60, 22 * 60, java.time.DayOfWeek.values().toSet()))
            setTimes("com.maps", com.joseantony.seastone.focus.SetTimes(9 * 60, 10 * 60, setOf(inThreeDays)))
        }
        install("com.maps", "Maps")
        install("com.video", "Videos")
        grantRequiredPermissions()
        Robolectric.buildActivity(MainActivity::class.java).setup()
        stoneSays("com.video", "Seals " + com.joseantony.seastone.ui.Times.minuteOfDay(app, 21 * 60))
        stoneSays("com.maps", "Seals " + com.joseantony.seastone.ui.SealText.dayName(inThreeDays))
    }

    private fun stoneSays(name: String, note: String) {
        compose.onNodeWithTag("stone:$name").assert(hasText(note, substring = true))
    }
}
