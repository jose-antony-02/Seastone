package com.joseantony.seastone

import android.app.AppOpsManager
import android.app.usage.UsageEvents.Event.ACTIVITY_PAUSED
import android.app.usage.UsageEvents.Event.ACTIVITY_RESUMED
import android.app.usage.UsageEvents.Event.SCREEN_NON_INTERACTIVE
import android.os.Process
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.joseantony.seastone.data.AppDatabase
import com.joseantony.seastone.focus.UsageHistory
import com.joseantony.seastone.ui.TimeActivity
import com.joseantony.seastone.ui.TimeReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.time.ZoneId

/** Minutes, openings, what is usual and the guess. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class YourTimeTest {
    @get:org.junit.Rule val compose = createEmptyComposeRule()

    private val zone = ZoneId.of("Europe/London")
    private fun at(text: String) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

    @Before fun setUp() {
        freshDatabase()
        UsageHistory.background = java.util.concurrent.Executor { it.run() }
    }

    private fun use(name: String, from: String, to: String) =
        listOf(Triple(name, ACTIVITY_RESUMED, at(from)), Triple(name, ACTIVITY_PAUSED, at(to)))

    private fun days(events: List<Triple<String, Int, Long>>) = UsageHistory.days(
        events, LocalDateTime.parse("2026-03-10T12:00").toLocalDate(), at("2026-03-10T12:00"), zone
    )

    @Test fun comingBackWithinThirtySecondsIsTheSameOpening() {
        val events = use("a", "2026-03-10T09:00:00", "2026-03-10T09:01:00") +
            use("a", "2026-03-10T09:01:30", "2026-03-10T09:02:00") +
            use("a", "2026-03-10T09:02:31", "2026-03-10T09:03:00") +
            listOf(
                Triple("a", ACTIVITY_RESUMED, at("2026-03-10T10:00")),
                Triple("android", SCREEN_NON_INTERACTIVE, at("2026-03-10T10:01")),
                Triple("a", ACTIVITY_RESUMED, at("2026-03-10T11:00"))
            )
        assertEquals(4, UsageHistory.openings(events, at("2026-03-10T12:00")).size)
        assertEquals(4, days(events).last().apps.getValue("a").opens)
    }

    @Test fun aVisitUnderThreeSecondsIsNoOpeningAndHidesNoOther() {
        // Blocked at 23:59:45, really opened 20 seconds later.
        val events = use("a", "2026-03-09T23:59:45", "2026-03-09T23:59:46") +
            use("a", "2026-03-10T00:00:05", "2026-03-10T00:01:00")
        val opened = UsageHistory.openings(events, at("2026-03-10T12:00"))
        assertEquals(listOf("a" to at("2026-03-10T00:00:05")), opened)
        assertEquals(1, days(events).last().apps.getValue("a").opens)
    }

    @Test fun movingBetweenScreensOfAnAppIsOneVisit() {
        val events = use("a", "2026-03-10T09:00:00", "2026-03-10T09:00:02") +
            use("a", "2026-03-10T09:00:02", "2026-03-10T09:00:04")
        assertEquals(1, UsageHistory.openings(events, at("2026-03-10T12:00")).size)
    }

    @Test fun aPhoneThatIsOffShowsNoApp() {
        val off = use("a", "2026-03-09T09:00", "2026-03-09T09:10").dropLast(1)
        // A flat battery: nothing is recorded until the next start.
        val flat = off + Triple("android", android.app.usage.UsageEvents.Event.DEVICE_STARTUP, at("2026-03-10T08:00"))
        assertEquals(0, days(flat).sumOf { it.apps["a"]?.minutes ?: 0 })
        val shut = off + Triple("android", android.app.usage.UsageEvents.Event.DEVICE_SHUTDOWN, at("2026-03-09T09:20")) +
            Triple("android", android.app.usage.UsageEvents.Event.DEVICE_STARTUP, at("2026-03-10T08:00"))
        assertEquals(20, days(shut).sumOf { it.apps["a"]?.minutes ?: 0 })
    }

    @Test fun usualIsTheAverageOfTheEarlierFullDays() {
        val events = use("a", "2026-03-07T12:00", "2026-03-07T12:50") + // the first, partial, day
            use("a", "2026-03-08T12:00", "2026-03-08T12:20") +
            use("a", "2026-03-09T12:00", "2026-03-09T12:40") +
            use("a", "2026-03-10T09:00", "2026-03-10T09:05")
        val days = days(events)
        assertEquals(30L, UsageHistory.usual(days, "a"))
        assertEquals(5, days.last().apps.getValue("a").minutes)
        assertEquals(50, days[days.size - 4].apps.getValue("a").minutes)
    }

    @Test fun withoutAnEarlierFullDayNothingIsUsual() {
        assertNull(UsageHistory.usual(days(use("a", "2026-03-10T09:00", "2026-03-10T09:05")), "a"))
    }

    @Test fun differencesAreSaidPlainly() {
        assertEquals("Same as usual.", TimeReport.comparedToUsual(20, 25))
        assertEquals("10\u00a0min less than usual.", TimeReport.comparedToUsual(45, 55))
        assertEquals("", TimeReport.comparedToUsual(45, null))
        assertEquals("Spot on.", TimeReport.guessResult(60, 65))
        assertEquals("It was 40\u00a0min more.", TimeReport.guessResult(60, 100))
    }

    private fun access(allowed: Boolean) = shadowOf(app.getSystemService(AppOpsManager::class.java)).setMode(
        AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName,
        if (allowed) AppOpsManager.MODE_ALLOWED else AppOpsManager.MODE_IGNORED
    )

    @Test fun theGuessIsAskedOnceADay() {
        usedToday(40)
        Robolectric.buildActivity(TimeActivity::class.java).setup()
        idle(100)
        compose.onNodeWithTag("tvGuess", useUnmergedTree = true).assertTextEquals("1\u00a0H\u00a000")
        compose.tap("btnReveal")
        compose.onNodeWithTag("tvGuessResult").assertExists()
        compose.onNodeWithTag("btnWeek").assertExists()
        org.junit.Assert.assertFalse(TimeActivity.guessDue(app, 40))
    }

    private fun usedToday(minutes: Long) {
        access(true)
        install("com.video")
        AppDatabase.getInstance(app).addBlockedApp("com.video")
        // Away from midnight, so that the visit is all of today.
        advance(Math.floorMod(12 * 60 - minuteFromNow(0), 1440).toLong())
        val now = com.joseantony.seastone.focus.TimeSource.System.now()
        val manager = shadowOf(app.getSystemService(android.app.usage.UsageStatsManager::class.java))
        manager.addEvent("com.video", now - minutes * 60_000, ACTIVITY_RESUMED)
        manager.addEvent("com.video", now - 1000, ACTIVITY_PAUSED)
    }

    @Test fun withAlmostNothingToGuessItIsNotAsked() {
        usedToday(5)
        Robolectric.buildActivity(TimeActivity::class.java).setup()
        idle(100)
        compose.onNodeWithTag("btnReveal").assertDoesNotExist()
        compose.onNodeWithTag("btnWeek").assertExists()
        // The day's question is still there for later.
        org.junit.Assert.assertTrue(TimeActivity.guessDue(app, 15))
    }

    @Test fun aGuessIsDueFrom15Minutes() {
        org.junit.Assert.assertTrue(TimeActivity.guessDue(app, 20))
        org.junit.Assert.assertFalse(TimeActivity.guessDue(app, 14))
    }

    @Test fun withoutAccessNothingIsAsked() {
        access(false)
        Robolectric.buildActivity(TimeActivity::class.java).setup()
        idle(100)
        compose.onNodeWithTag("btnUsageAccess").assertExists()
        compose.onNodeWithTag("btnReveal").assertDoesNotExist()
    }
}
