package com.joseantony.seastone.focus

import android.content.Context
import com.joseantony.seastone.app
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.time.ZoneId

private const val MINUTE = 60_000L
private const val HOUR = 60 * MINUTE

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LimitsTest {
    private class Clock : DayClock {
        var zoneId: ZoneId = ZoneId.of("Asia/Kolkata")
        var now = LocalDateTime.of(2026, 3, 10, 12, 0).atZone(zoneId).toInstant().toEpochMilli()
        var since = HOUR
        override fun now() = now
        override fun zone() = zoneId
        override fun elapsed() = since
        fun pass(millis: Long) { now += millis; since += millis }
    }

    private val prefs = app.getSharedPreferences("limits-test", Context.MODE_PRIVATE)
    private val clock = Clock()
    private var limits = Limits(prefs, clock)

    @Before fun setUp() {
        prefs.edit().clear().commit()
    }

    private fun restart() { limits = Limits(prefs, clock) }

    /** The app stays in front, noticed once a second as the service does. */
    private fun use(name: String, millis: Long) {
        limits.seen(name)
        var left = millis
        while (left > 0) {
            val step = minOf(1000L, left)
            clock.pass(step)
            limits.seen(name)
            left -= step
        }
    }

    private fun leaveFor(millis: Long) {
        limits.away()
        clock.pass(millis)
    }

    @Test fun onlyTimeInFrontCounts() {
        limits.setLimit("a", Limit(minutes = 30))
        use("a", 10 * MINUTE)
        leaveFor(60 * MINUTE)
        use("a", 5 * MINUTE)
        assertEquals(15 * MINUTE, limits.usage("a").usedMillis)
    }

    @Test fun switchingToAnotherAppStopsTheCount() {
        limits.setLimit("a", Limit(minutes = 30))
        use("a", MINUTE)
        use("other", 10 * MINUTE)
        assertEquals(MINUTE, limits.usage("a").usedMillis)
    }

    @Test fun atZeroTheAppIsSealedUntilMidnight() {
        limits.setLimit("a", Limit(minutes = 30))
        use("a", 29 * MINUTE)
        assertNull(limits.sealOf("a"))
        use("a", MINUTE)
        assertEquals(Seal.TIME, limits.sealOf("a"))
        leaveFor(11 * HOUR)
        assertEquals(Seal.TIME, limits.sealOf("a"))
        clock.pass(HOUR)
        assertNull(limits.sealOf("a"))
    }

    @Test fun theWarningComesOnceWhenFiveMinutesAreLeft() {
        limits.setLimit("a", Limit(minutes = 10))
        use("a", 4 * MINUTE)
        assertFalse(limits.takeWarning("a"))
        use("a", MINUTE)
        assertTrue(limits.takeWarning("a"))
        use("a", MINUTE)
        restart()
        assertFalse(limits.takeWarning("a"))
    }

    @Test fun theLastOpeningCanBeFinishedThenTheAppIsSealed() {
        limits.setLimit("a", Limit(opens = 2))
        use("a", MINUTE)
        leaveFor(MINUTE)
        use("a", MINUTE)
        assertEquals(2, limits.usage("a").opens)
        assertNull("still being used", limits.sealOf("a"))
        leaveFor(20_000)
        assertNull("back within 30 seconds", limits.sealOf("a"))
        use("a", MINUTE)
        assertEquals(2, limits.usage("a").opens)
        leaveFor(31_000)
        assertEquals(Seal.OPENS, limits.sealOf("a"))
    }

    @Test fun aKilledProcessLosesLittleAndKeepsTheVisit() {
        limits.setLimit("a", Limit(minutes = 30, opens = 5))
        use("a", 10 * MINUTE + 4000)
        restart()
        val used = limits.usage("a").usedMillis
        assertTrue("$used", used >= 10 * MINUTE - 6000)
        use("a", MINUTE)
        assertEquals(1, limits.usage("a").opens)
    }

    @Test fun aLongGapWithoutSightingsIsNotCounted() {
        limits.setLimit("a", Limit(minutes = 30))
        limits.seen("a")
        clock.pass(HOUR)
        limits.seen("a")
        assertEquals(Limits.LONGEST_GAP_MILLIS, limits.usage("a").usedMillis)
    }

    @Test fun timeAcrossMidnightBelongsToTheNewDay() {
        limits.setLimit("a", Limit(minutes = 30))
        clock.pass(12 * HOUR - 10 * MINUTE)
        use("a", 25 * MINUTE)
        assertEquals(15 * MINUTE, limits.usage("a").usedMillis)
    }

    @Test fun turningTheClockBackGivesNothingBackAndReturningGivesNothingNew() {
        limits.setLimit("a", Limit(minutes = 5))
        use("a", 5 * MINUTE)
        clock.now -= 48 * HOUR
        assertEquals(Seal.TIME, limits.sealOf("a"))
        clock.now += 48 * HOUR
        assertEquals(Seal.TIME, limits.sealOf("a"))
    }

    @Test fun timeStillCountsWithTheClockSetBackADay() {
        limits.setLimit("a", Limit(minutes = 5))
        use("a", MINUTE)
        clock.now -= 24 * HOUR
        use("a", 4 * MINUTE)
        assertEquals(Seal.TIME, limits.sealOf("a"))
    }

    @Test fun aClockLeftBehindNeverSealsForMoreThanADay() {
        limits.setLimit("a", Limit(minutes = 5))
        use("a", 5 * MINUTE)
        limits.away()
        clock.now -= 30 * 24 * HOUR
        assertEquals(Seal.TIME, limits.sealOf("a"))
        clock.pass(23 * HOUR)
        assertEquals(Seal.TIME, limits.sealOf("a"))
        clock.pass(2 * HOUR)
        assertNull(limits.sealOf("a"))
    }

    @Test fun changingTimeZoneDoesNotGiveANewDay() {
        limits.setLimit("a", Limit(minutes = 5))
        use("a", 5 * MINUTE)
        clock.zoneId = ZoneId.of("Pacific/Kiritimati") // already tomorrow there
        assertEquals(Seal.TIME, limits.sealOf("a"))
        clock.zoneId = ZoneId.of("Pacific/Honolulu")
        assertEquals(Seal.TIME, limits.sealOf("a"))
    }

    @Test fun stricterIsAtOnceAndLooserWaitsForMidnight() {
        limits.setLimit("a", Limit(minutes = 30, opens = 10, pause = true))
        limits.setLimit("a", Limit(minutes = 60, opens = 5, pause = false))
        assertEquals(Limit(30, 5, true), limits.limitFor("a"))
        assertEquals(Limit(60, 5, false), limits.pendingFor("a")?.limit)
        clock.pass(11 * HOUR)
        assertEquals(Limit(30, 5, true), limits.limitFor("a"))
        clock.pass(HOUR)
        assertEquals(Limit(60, 5, false), limits.limitFor("a"))
        assertNull(limits.pendingFor("a"))
    }

    @Test fun removingALimitWaitsAndCanBeCancelled() {
        limits.setLimit("a", Limit(minutes = 30))
        limits.setLimit("a", Limit())
        assertEquals(Limit(minutes = 30), limits.limitFor("a"))
        assertNotNull(limits.pendingFor("a"))
        limits.cancelPending("a")
        clock.pass(24 * HOUR)
        assertEquals(Limit(minutes = 30), limits.limitFor("a"))
        limits.setLimit("a", Limit())
        clock.pass(24 * HOUR)
        assertNull(limits.limitFor("a"))
        assertTrue(limits.limitedApps().isEmpty())
    }

    @Test fun emergencyAppsAreAddedAtOnceOnlyDuringFirstSetup() {
        limits.seedEmergencyApps { setOf("maps") }
        limits.addEmergencyApp("mail")
        assertEquals(setOf("maps", "mail"), limits.emergencyApps())
        limits.finishSetup()
        restart()
        limits.addEmergencyApp("game")
        assertFalse("game" in limits.emergencyApps())
        assertEquals(setOf("game"), limits.pendingEmergencyApps())
        clock.pass(12 * HOUR)
        assertTrue("game" in limits.emergencyApps())
    }

    @Test fun removingAnEmergencyAppIsAtOnceAndCancelsAWaitingOne() {
        limits.seedEmergencyApps { setOf("maps") }
        limits.finishSetup()
        limits.removeEmergencyApp("maps")
        assertTrue(limits.emergencyApps().isEmpty())
        limits.seedEmergencyApps { setOf("maps") }
        assertTrue("seeded once only", limits.emergencyApps().isEmpty())
        limits.addEmergencyApp("game")
        limits.removeEmergencyApp("game")
        clock.pass(24 * HOUR)
        assertTrue(limits.emergencyApps().isEmpty())
    }

    @Test fun threeEmergencyUsesADay() {
        repeat(3) { assertTrue(limits.spendEmergencyUse()) }
        restart()
        assertFalse(limits.spendEmergencyUse())
        clock.now -= 24 * HOUR
        assertFalse("clock turned back", limits.spendEmergencyUse())
        clock.now += 24 * HOUR
        clock.pass(12 * HOUR)
        assertEquals(3, limits.emergencyUsesLeft())
    }

    @Test fun theDecisionKeepsSafeAppsOpenWhateverElseIsTrue() {
        val worst = AppSituation(alwaysOpen = true, locked = true, seal = Seal.TIME, needsPause = true)
        assertEquals(Verdict.ALLOW, AppRules.decide(worst))
        assertEquals(Verdict.LOCKED, AppRules.decide(worst.copy(alwaysOpen = false)))
        assertEquals(Verdict.ALLOW, AppRules.decide(worst.copy(alwaysOpen = false, emergencyOpen = true)))
        val limited = AppSituation(alwaysOpen = false, seal = Seal.OPENS, needsPause = true)
        assertEquals(Verdict.SEALED_OPENS, AppRules.decide(limited))
        assertEquals(Verdict.ALLOW, AppRules.decide(limited.copy(appCall = true)))
        assertEquals(Verdict.PAUSE, AppRules.decide(limited.copy(seal = null)))
    }
}
