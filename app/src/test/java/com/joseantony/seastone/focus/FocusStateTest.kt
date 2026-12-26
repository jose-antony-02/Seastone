package com.joseantony.seastone.focus

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FocusStateTest {
    private class FakeTime(var zoneId: ZoneId = ZoneId.of("Asia/Kolkata")) : TimeSource {
        var millis = 0L
        override fun now() = millis
        override fun zone() = zoneId
        fun at(text: String) {
            millis = ZonedDateTime.of(LocalDateTime.parse(text), zoneId).toInstant().toEpochMilli()
        }
        fun forward(minutes: Long) { millis += minutes * 60_000 }
        fun local(): String = java.time.Instant.ofEpochMilli(millis).atZone(zoneId).toLocalDateTime().toString()
        fun local(at: Long?): String? =
            at?.let { java.time.Instant.ofEpochMilli(it).atZone(zoneId).toLocalDateTime().toString() }
    }

    private class FakeLog : FocusLog {
        var startedAt: Long? = null
        val minutes = mutableListOf<Long>()
        override fun isOpen() = startedAt != null
        override fun begin(at: Long) { startedAt = at }
        override fun discard() { startedAt = null }
        override fun end(at: Long) {
            minutes += (at - startedAt!!) / 60_000
            startedAt = null
        }
    }

    private val prefs = RuntimeEnvironment.getApplication()
        .getSharedPreferences("focus-state-test", Context.MODE_PRIVATE)
    private val time = FakeTime()
    private val log = FakeLog()
    /** A new instance each time, as after process death or a reboot. */
    private fun state() = FocusState(prefs, time, log)

    @Before fun setUp() {
        prefs.edit().clear().commit()
        time.at("2026-03-10T15:00")
    }

    @Test fun lockSurvivesARestartAndEndsWithoutAnyAlarm() {
        state().startSession(7 * 60)
        time.forward(60)
        assertTrue(state().isBlockingNow())
        time.forward(24 * 60)
        assertFalse(state().isLocked())
        assertNull(state().nextChangeAt())
    }

    @Test fun timedSessionEndsByItselfAndCanBeExtended() {
        state().startSession(25)
        state().extendSession(5)
        time.forward(29)
        assertTrue(state().isBlockingNow())
        time.forward(1)
        assertFalse(state().isLocked())
    }

    @Test fun overridePausesForThirtyMinutesThenBlockingResumes() {
        state().startSession(7 * 60)
        state().startOverride()
        assertNotNull(state().overrideEndsAt())
        assertTrue("the lock itself stays on", state().isBlockingNow())
        time.forward(29)
        assertNotNull(state().overrideEndsAt())
        time.forward(1)
        assertNull(state().overrideEndsAt())
        assertTrue(state().isBlockingNow())
    }

    @Test fun turningTheClockBackEndsAnOverride() {
        state().startSession(7 * 60)
        state().startOverride()
        time.forward(-10)
        assertNull(state().overrideEndsAt())
        assertTrue(state().isBlockingNow())
    }

    @Test fun movingTheClockForwardPastTheEndUnlocks() {
        state().startSession(7 * 60)
        time.forward(8 * 60)
        assertFalse(state().isLocked())
    }

    @Test fun changingTimeZoneKeepsTheSameRemainingTime() {
        state().startSession(7 * 60)
        val before = state().sessionEndsAt()
        time.zoneId = ZoneId.of("Europe/London")
        assertEquals(before, state().sessionEndsAt())
        assertTrue(state().isBlockingNow())
    }

    @Test fun statisticsStopAtTheEndOfTheLockNotWhenNoticed() {
        state().startSession(25)
        time.forward(600)
        state().reconcile()
        state().reconcile()
        assertEquals(listOf(25L), log.minutes)
    }

    @Test fun aRecordLeftOpenByTheOldVersionIsNotCounted() {
        log.begin(time.now() - 3 * 24 * 60 * 60_000L)
        state().reconcile()
        assertFalse(log.isOpen())
        assertEquals(emptyList<Long>(), log.minutes)
    }

    @Test fun endingAnAlreadyFinishedSessionAddsNoTime() {
        state().startSession(25)
        time.forward(600)
        state().stopSession()
        assertEquals(listOf(25L), log.minutes)
    }

    /** Version 1.0 stored when "Seal all" ended. */
    private fun upgrade(endsIn: Long): Int {
        prefs.edit().putLong("focus_end_at", time.now() + endsIn)
            .putInt("reset_hour", 22).putInt("reset_minute", 0).commit()
        var sealed = 0
        val extras = object : LockExtras {
            override fun sealPicked() { sealed++ }
        }
        FocusState(prefs, time, log, extras)
        FocusState(prefs, time, log, extras)
        assertFalse(prefs.contains("focus_end_at") || prefs.contains("reset_hour"))
        return sealed
    }

    @Test fun aSealAllRunningAtTheUpdateSealsTheAppsOnce() = assertEquals(1, upgrade(60_000))

    @Test fun aSealAllThatHadEndedIsOnlyCleanedUp() = assertEquals(0, upgrade(-60_000))

}
