package com.joseantony.seastone.focus

import android.content.Context
import android.content.SharedPreferences
import com.joseantony.seastone.app
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZoneId

/** The stored seals: with limits, a reboot, a moved clock and undo. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SealsTest {
    private val zone = ZoneId.of("Europe/London")
    private fun at(text: String) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

    private class Clock(var wall: Long, private val zone: ZoneId) : SealClock {
        var since = 1_000_000L
        var boots = 1
        override fun now() = wall
        override fun zone() = zone
        override fun elapsed() = since
        override fun boot() = boots
    }

    private lateinit var clock: Clock
    private lateinit var prefs: SharedPreferences
    private lateinit var limits: Limits
    private lateinit var seals: Seals

    private val office = SetTimes(9 * 60, 18 * 60, DayOfWeek.values().toSet())

    @Before fun setUp() {
        clock = Clock(at("2026-03-09T12:00"), zone)
        prefs = app.getSharedPreferences("seals-test", Context.MODE_PRIVATE).also { it.edit().clear().commit() }
        limits = Limits(app.getSharedPreferences("limits-test", Context.MODE_PRIVATE).also {
            it.edit().clear().commit()
        }, clock)
        seals = Seals(prefs, clock, limits)
    }

    /** A new process, as after a reboot: only what was stored remains. */
    private fun restart() {
        clock.boots++
        clock.since = 5_000
        seals = Seals(prefs, clock, limits)
    }

    private fun pass(millis: Long) {
        clock.wall += millis
        clock.since += millis
    }

    @Test fun aSealAndSetTimesSurviveAReboot() {
        seals.seal("a")
        seals.setTimes("b", office)
        restart()
        assertEquals(Shut.Why.SEALED, seals.shut("a")!!.why)
        assertEquals(office, seals.plan("b").times)
        assertEquals(setOf("a", "b"), seals.apps())
    }

    @Test fun aLimitStaysUnderASealAndComesBack() {
        seals.setLimit("a", Limit(minutes = 30))
        seals.seal("a")
        seals.unseal("a")
        assertEquals(Choice.LIMIT, seals.choice("a"))
        assertEquals(Shut.Why.OPENING, seals.shut("a")!!.why)
        pass(12 * 60 * 60_000L)
        assertNull(seals.shut("a"))
        assertEquals(30, limits.limitFor("a")!!.minutes)
    }

    @Test fun setTimesToLimitAppliesBothUntilMidnight() {
        seals.setTimes("a", office)
        seals.setLimit("a", Limit(minutes = 30))
        assertEquals(30, limits.limitFor("a")!!.minutes)
        assertEquals(Shut.Why.SET_TIMES, seals.shut("a")!!.why)
        assertEquals(Choice.LIMIT, seals.choice("a"))
        pass(24 * 60 * 60_000L)
        assertNull(seals.shut("a"))
    }

    @Test fun limitToSetTimesKeepsTheLimitUntilMidnight() {
        seals.setLimit("a", Limit(minutes = 30))
        seals.setTimes("a", office)
        assertEquals(30, limits.limitFor("a")!!.minutes)
        assertEquals(Choice.SET_TIMES, seals.choice("a"))
        pass(12 * 60 * 60_000L)
        assertNull(limits.limitFor("a"))
    }

    @Test fun aClockMovedBackDoesNotEndAWait() {
        seals.seal("a")
        seals.unseal("a")
        clock.wall = at("2026-03-01T12:00")
        clock.since += 60 * 60_000L
        assertEquals(Shut.Why.OPENING, seals.shut("a")!!.why)
    }

    @Test fun undoPutsBackExactlyWhatWasThere() {
        seals.setLimit("a", Limit(minutes = 30))
        seals.seal("a")
        assertEquals(60, seals.undoSeconds("a"))
        pass(59_000)
        seals.undo("a")
        assertNull(seals.shut("a"))
        assertEquals(Choice.LIMIT, seals.choice("a"))
    }

    @Test fun undoIsOverAfterAMinuteOrAReboot() {
        seals.seal("a")
        pass(60_000)
        seals.undo("a")
        assertEquals(Shut.Why.SEALED, seals.shut("a")!!.why)
        seals.seal("b")
        restart()
        assertEquals(0, seals.undoSeconds("b"))
        seals.undo("b")
        assertEquals(Shut.Why.SEALED, seals.shut("b")!!.why)
    }

    @Test fun sealingAgainGivesNoNewUndo() {
        seals.seal("a")
        pass(61_000)
        seals.seal("a")
        assertEquals(0, seals.undoSeconds("a"))
        seals.sealAll(setOf("a"))
        assertEquals(0, seals.undoAllSeconds())
    }

    @Test fun keepingItSealedCannotBeUndone() {
        seals.seal("a")
        pass(61_000)
        seals.unseal("a")
        seals.seal("a")
        assertEquals(0, seals.undoSeconds("a"))
    }

    @Test fun undoingSealAllLeavesEarlierSeals() {
        seals.seal("old")
        pass(61_000)
        seals.setTimes("timed", office)
        seals.sealAll(setOf("old", "new", "timed"))
        assertEquals(60, seals.undoAllSeconds())
        seals.undoAll()
        assertEquals(Shut.Why.SEALED, seals.shut("old")!!.why)
        assertNull(seals.shut("new"))
        assertEquals(Shut.Why.SET_TIMES, seals.shut("timed")!!.why)
        assertEquals(0, seals.undoAllSeconds())
    }

    @Test fun choosingSomethingElseForgetsTheUndo() {
        seals.seal("a")
        seals.open("a")
        assertEquals(0, seals.undoSeconds("a"))
        assertEquals(Shut.Why.OPENING, seals.shut("a")!!.why)
    }

    @Test fun aPlanThatCannotBeReadLeavesTheAppOpen() {
        prefs.edit().putString("times:a", "nonsense").commit()
        assertNull(seals.shut("a"))
        assertEquals(emptySet<String>(), seals.apps())
    }
}
