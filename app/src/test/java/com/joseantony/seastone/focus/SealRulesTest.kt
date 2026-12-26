package com.joseantony.seastone.focus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.LocalDateTime
import java.time.ZoneId

/** Sealed and set times, as plain rules. 2026-03-09 is a Monday. */
class SealRulesTest {
    private val zone = ZoneId.of("Europe/London")
    private fun at(text: String) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

    private val everyDay = DayOfWeek.values().toSet()
    private val office = SetTimes(9 * 60, 18 * 60, everyDay)
    private val evening = SetTimes(20 * 60, 22 * 60, everyDay)
    private val midnight = at("2026-03-10T00:00")

    private fun SealPlan.shutAt(text: String) = due(at(text), 0).shut(at(text), zone)

    @Test fun aSealHasNoEnd() {
        val plan = SealPlan().seal()
        assertEquals(Shut(Shut.Why.SEALED, null), plan.shutAt("2026-03-09T12:00"))
        assertEquals(Shut(Shut.Why.SEALED, null), plan.shutAt("2027-03-09T12:00"))
        assertEquals(Choice.SEALED, plan.choice(hasLimit = true))
    }

    @Test fun unsealingWaitsForMidnightAndBringsBackWhatWasUnder() {
        val plan = SealPlan(times = office).seal().unsealAt(midnight)
        assertEquals(Shut(Shut.Why.OPENING, midnight), plan.shutAt("2026-03-09T23:59"))
        assertNull(plan.shutAt("2026-03-10T00:00"))
        assertEquals(Shut.Why.SET_TIMES, plan.shutAt("2026-03-10T09:00")!!.why)
        assertEquals(Choice.SET_TIMES, plan.choice(hasLimit = false))
    }

    @Test fun keepingItSealedCancelsTheWait() {
        val plan = SealPlan().seal().unsealAt(midnight).seal()
        assertEquals(Shut.Why.SEALED, plan.shutAt("2026-03-11T12:00")!!.why)
    }

    @Test fun choosingAnythingElseWhileSealedStartsAtMidnight() {
        for (choice in listOf(Choice.OPEN, Choice.LIMIT)) {
            val plan = SealPlan().seal().choose(choice, midnight)
            assertEquals(Shut.Why.OPENING, plan.shutAt("2026-03-09T12:00")!!.why)
            assertNull(plan.shutAt("2026-03-10T12:00"))
        }
    }

    @Test fun setTimesAreShutOnlyInsideThem() {
        val plan = SealPlan().choose(Choice.SET_TIMES, midnight, office)
        assertNull(plan.shutAt("2026-03-09T08:59"))
        assertEquals(Shut(Shut.Why.SET_TIMES, at("2026-03-09T18:00")), plan.shutAt("2026-03-09T09:00"))
        assertNull(plan.shutAt("2026-03-09T18:00"))
    }

    @Test fun anOvernightTimeBelongsToTheDayItStarts() {
        val plan = SealPlan(times = SetTimes(22 * 60, 7 * 60, setOf(FRIDAY)))
        assertNull(plan.shutAt("2026-03-13T06:00")) // Friday morning: Thursday is not chosen.
        assertEquals(at("2026-03-14T07:00"), plan.shutAt("2026-03-13T23:00")!!.until)
        assertEquals(at("2026-03-14T07:00"), plan.shutAt("2026-03-14T06:59")!!.until)
        assertNull(plan.shutAt("2026-03-14T23:00"))
    }

    @Test fun onlyTheChosenDaysCount() {
        val plan = SealPlan(times = SetTimes(9 * 60, 18 * 60, setOf(MONDAY)))
        assertEquals(Shut.Why.SET_TIMES, plan.shutAt("2026-03-09T12:00")!!.why)
        assertNull(plan.shutAt("2026-03-10T12:00"))
    }

    @Test fun newTimesStartNowAndOldOnesStopAtMidnight() {
        val plan = SealPlan(times = office).choose(Choice.SET_TIMES, midnight, evening)
        assertEquals(Shut.Why.SET_TIMES, plan.shutAt("2026-03-09T12:00")!!.why)
        assertEquals(Shut.Why.SET_TIMES, plan.shutAt("2026-03-09T21:00")!!.why)
        assertNull(plan.shutAt("2026-03-10T12:00"))
        assertEquals(Shut.Why.SET_TIMES, plan.shutAt("2026-03-10T21:00")!!.why)
    }

    @Test fun leavingSetTimesKeepsThemUntilMidnight() {
        val plan = SealPlan(times = office).choose(Choice.LIMIT, midnight)
        assertEquals(Shut.Why.SET_TIMES, plan.shutAt("2026-03-09T17:00")!!.why)
        assertNull(plan.shutAt("2026-03-10T12:00"))
        assertEquals(Choice.LIMIT, plan.choice(hasLimit = true))
    }

    @Test fun anOldOvernightTimeIsCutAtMidnight() {
        val plan = SealPlan(times = SetTimes(22 * 60, 7 * 60, everyDay)).choose(Choice.OPEN, midnight)
        assertEquals(midnight, plan.shutAt("2026-03-09T23:00")!!.until)
        assertNull(plan.shutAt("2026-03-10T00:00"))
    }

    @Test fun goingBackToTheOldTimesLeavesNoCopy() {
        val plan = SealPlan(times = office)
            .choose(Choice.SET_TIMES, midnight, evening).choose(Choice.SET_TIMES, midnight, office)
        assertEquals(office, plan.times)
        assertEquals(listOf(evening), plan.old.map { it.times })
    }

    @Test fun timesThatRunIntoEachOtherShowTheLastEnd() {
        val plan = SealPlan(times = SetTimes(9 * 60, 12 * 60, everyDay))
            .choose(Choice.SET_TIMES, midnight, SetTimes(12 * 60, 14 * 60, everyDay))
        assertEquals(at("2026-03-09T14:00"), plan.shutAt("2026-03-09T10:00")!!.until)
    }

    @Test fun clocksGoingForwardKeepTheWallTimes() {
        // In London 01:00 to 02:00 does not exist on 2026-03-29.
        val plan = SealPlan(times = SetTimes(0, 3 * 60, everyDay))
        assertEquals(2 * 60 * 60_000L, plan.shutAt("2026-03-29T00:00")!!.until!! - at("2026-03-29T00:00"))
    }

    @Test fun theNextChangeIsTheStartOrTheEnd() {
        val plan = SealPlan(times = office)
        assertEquals(at("2026-03-09T09:00"), plan.nextChange(at("2026-03-09T08:00"), zone))
        assertEquals(at("2026-03-09T18:00"), plan.nextChange(at("2026-03-09T12:00"), zone))
        assertEquals(midnight, SealPlan().seal().unsealAt(midnight).nextChange(at("2026-03-09T12:00"), zone))
        assertNull(SealPlan().seal().nextChange(at("2026-03-09T12:00"), zone))
    }

    @Test fun aClockTurnedBackCannotHoldASealWaitingForEver() {
        var plan = SealPlan().seal().unsealAt(midnight)
        val wrong = at("2026-03-01T12:00")
        plan = plan.due(wrong, 1_000)
        assertTrue(plan.sealed)
        plan = plan.due(wrong, 1_000 + Deadline.DAY)
        assertFalse(plan.sealed)
    }

    @Test fun equalTimesAndNoDaysAreNotAllowed() {
        assertFalse(SetTimes.isValid(60, 60, everyDay))
        assertFalse(SetTimes.isValid(60, 120, emptySet()))
    }

    @Test fun undoLastsOneMinuteAndNotPastAReboot() {
        val mark = UndoMark(10_000, 3, false, null)
        assertEquals(60, mark.secondsLeft(10_000, 3))
        assertEquals(1, mark.secondsLeft(69_999, 3))
        assertEquals(0, mark.secondsLeft(70_000, 3))
        assertEquals(0, mark.secondsLeft(20_000, 4))
        assertEquals(0, mark.secondsLeft(5_000, 3))
    }
}
