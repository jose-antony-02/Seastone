package com.joseantony.seastone.focus

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/*
 * The rules of sealing, with no Android in them.
 *
 * A new rule starts now. An old rule stops at the next local midnight, and until
 * then both apply. A daily limit follows the same principle and is kept by
 * [Limits]; this file holds "Sealed" and "Sealed at set times".
 */

/** The one main choice for an app. */
enum class Choice { SEALED, SET_TIMES, LIMIT, OPEN }

/**
 * Shut from [from] to [to] (minutes after midnight) on [days]. A [to] before
 * [from] is the next morning; the day is the day the time starts.
 */
data class SetTimes(val from: Int, val to: Int, val days: Set<DayOfWeek>) {
    init {
        require(from in 0 until DAY_MINUTES && to in 0 until DAY_MINUTES)
        require(isValid(from, to, days))
    }

    /** When the time that holds [now] ends, or null when none does. */
    fun endsAt(now: Long, zone: ZoneId): Long? {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        // Yesterday's time may still be running after midnight.
        return listOf(today.minusDays(1), today)
            .filter { it.dayOfWeek in days }
            .firstNotNullOfOrNull { date ->
                val start = at(date, from, zone)
                val end = at(if (to > from) date else date.plusDays(1), to, zone)
                end.takeIf { now >= start && now < end }
            }
    }

    /** The next moment one of these times starts, after [now]. */
    fun nextStart(now: Long, zone: ZoneId): Long? {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return (0L..7L).map { today.plusDays(it) }
            .filter { it.dayOfWeek in days }
            .map { at(it, from, zone) }
            .firstOrNull { it > now }
    }

    private fun at(date: LocalDate, minute: Int, zone: ZoneId): Long =
        ZonedDateTime.of(date, LocalTime.of(minute / 60, minute % 60), zone).toInstant().toEpochMilli()

    companion object {
        const val DAY_MINUTES = 24 * 60

        fun isValid(from: Int, to: Int, days: Set<DayOfWeek>) = from != to && days.isNotEmpty()
    }
}

/** Times that were replaced, and still apply until [until]. */
data class OldTimes(val times: SetTimes, val until: Deadline)

/** Why an app is shut now, and until when; a null [until] means until unsealed. */
data class Shut(val why: Why, val until: Long?) {
    enum class Why {
        /** Sealed, with no end. */
        SEALED,
        /** Sealed, and unsealing was asked for. */
        OPENING,
        SET_TIMES
    }
}

/** Everything about sealing one app. */
data class SealPlan(
    val sealed: Boolean = false,
    /** Set once unsealing was asked for: the seal ends here. */
    val sealEnds: Deadline? = null,
    val times: SetTimes? = null,
    val old: List<OldTimes> = emptyList()
) {
    val isEmpty: Boolean get() = !sealed && times == null && old.isEmpty()

    /** Sealed with no end. */
    val sealedForGood: Boolean get() = sealed && sealEnds == null

    /** Drops whatever has run out. */
    fun due(now: Long, elapsed: Long): SealPlan {
        val end = sealEnds?.check(now, elapsed)
        val over = sealEnds != null && end == null
        return copy(
            sealed = sealed && !over,
            sealEnds = end,
            old = old.mapNotNull { entry -> entry.until.check(now, elapsed)?.let { entry.copy(until = it) } }
        )
    }

    fun seal() = copy(sealed = true, sealEnds = null)

    /** The seal stays until [midnight]; what is underneath comes back then. */
    fun unsealAt(midnight: Long) =
        if (sealedForGood) copy(sealEnds = Deadline(midnight)) else this

    /** New times apply now; the ones they replace apply until [midnight] too. */
    fun withTimes(new: SetTimes?, midnight: Long): SealPlan {
        val replaced = times?.takeIf { it != new }?.let { OldTimes(it, Deadline(midnight)) }
        return copy(
            times = new,
            old = (old + listOfNotNull(replaced)).filter { it.times != new }.distinctBy { it.times }
        )
    }

    /**
     * Picking [choice] on the app's page. [new] is needed for set times. A seal
     * that is there stays until [midnight] unless the choice is Sealed.
     */
    fun choose(choice: Choice, midnight: Long, new: SetTimes? = null): SealPlan = when (choice) {
        Choice.SEALED -> seal()
        Choice.SET_TIMES -> withTimes(requireNotNull(new), midnight).unsealAt(midnight)
        Choice.LIMIT, Choice.OPEN -> withTimes(null, midnight).unsealAt(midnight)
    }

    fun shut(now: Long, zone: ZoneId): Shut? {
        if (sealed) {
            return if (sealEnds == null) Shut(Shut.Why.SEALED, null) else Shut(Shut.Why.OPENING, sealEnds.at)
        }
        var end = timesEnd(now, zone) ?: return null
        // One time may run into the next, old or new.
        repeat(MOST_CHAINED) { end = timesEnd(end, zone) ?: return Shut(Shut.Why.SET_TIMES, end) }
        return Shut(Shut.Why.SET_TIMES, end)
    }

    private fun timesEnd(at: Long, zone: ZoneId): Long? = listOfNotNull(
        times?.endsAt(at, zone),
        old.mapNotNull { entry ->
            if (at >= entry.until.at) null
            else entry.times.endsAt(at, zone)?.let { minOf(it, entry.until.at) }
        }.maxOrNull()
    ).maxOrNull()

    /** The next moment this app opens or shuts by itself, or null. */
    fun nextChange(now: Long, zone: ZoneId): Long? {
        if (sealed) return sealEnds?.at
        val starts = listOfNotNull(times?.nextStart(now, zone)) +
            old.mapNotNull { entry -> entry.times.nextStart(now, zone)?.takeIf { it < entry.until.at } }
        return (starts + listOfNotNull(shut(now, zone)?.until)).minOrNull()
    }

    /**
     * The choice that is in force once the waiting is over. [hasLimit] says
     * whether a daily limit will still be there then.
     */
    fun choice(hasLimit: Boolean): Choice = when {
        sealedForGood -> Choice.SEALED
        times != null -> Choice.SET_TIMES
        hasLimit -> Choice.LIMIT
        else -> Choice.OPEN
    }

    private companion object {
        const val MOST_CHAINED = 4
    }
}

/**
 * What a sealing changed, so that it can be taken back for a minute. Measured in
 * time since boot, which the user cannot set.
 */
data class UndoMark(
    val elapsed: Long,
    val boot: Int,
    /** What the seal was before: none, or one that was waiting to end. */
    val wasSealed: Boolean,
    val wasEnding: Deadline?
) {
    fun secondsLeft(now: Long, bootNow: Int): Int {
        if (bootNow != boot || now < elapsed) return 0
        return ((WINDOW_MILLIS - (now - elapsed) + 999) / 1000).coerceAtLeast(0).toInt()
    }

    fun restore(plan: SealPlan) = plan.copy(sealed = wasSealed, sealEnds = wasEnding)

    companion object {
        const val WINDOW_MILLIS = 60_000L
    }
}
