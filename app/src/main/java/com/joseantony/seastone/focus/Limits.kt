package com.joseantony.seastone.focus

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import java.time.Instant
import java.time.ZoneId

/** The time, as the limits see it. */
interface DayClock {
    /** The time with any detected forward clock change taken off. */
    fun now(): Long
    fun zone(): ZoneId
    /** Time since boot, which the user cannot set. */
    fun elapsed(): Long
}

/** What has been used of one app's allowance today. */
data class Usage(val usedMillis: Long = 0, val opens: Int = 0, val warned: Boolean = false)

/** A looser limit that waits for midnight. */
data class PendingLimit(val limit: Limit, val deadline: Deadline)

/**
 * Daily limits, the Emergency apps list and the count of emergency uses, with the
 * measuring of time spent in limited apps. Stricter changes apply at once and
 * looser ones at the next local midnight.
 */
class Limits(private val prefs: SharedPreferences, private val clock: DayClock) {

    private class Record(var deadline: Deadline, var dayStart: Long, var usage: Usage)

    private val records = HashMap<String, Record>()
    /** The limited app in front, and when it was last seen there. */
    private var front: String? = null
    private var frontSeenAt = 0L
    private var savedAt = 0L

    // --- limits ---

    @Synchronized
    fun limitedApps(): Set<String> {
        applyDueChanges()
        return keys(LIMIT)
    }

    @Synchronized
    fun limitFor(packageName: String): Limit? {
        applyDueChanges()
        return readLimit(prefs.getString(LIMIT + packageName, null))
    }

    @Synchronized
    fun pendingFor(packageName: String): PendingLimit? {
        applyDueChanges()
        val parts = prefs.getString(PENDING + packageName, null)?.split(SEPARATOR) ?: return null
        val limit = readLimit(parts.take(3).joinToString(SEPARATOR)) ?: Limit()
        return PendingLimit(limit, Deadline(parts[3].toLong(), parts[4].toLong()))
    }

    @Synchronized
    fun setLimit(packageName: String, wanted: Limit) {
        val current = limitFor(packageName) ?: Limit()
        // Anything stricter now; whatever is looser than that waits.
        val atOnce = current.tightenedWith(wanted)
        val edit = prefs.edit()
        if (atOnce.isNone) edit.remove(LIMIT + packageName) else edit.putString(LIMIT + packageName, write(atOnce))
        if (atOnce == wanted) {
            edit.remove(PENDING + packageName)
        } else {
            val old = pendingFor(packageName)
            val deadline = old?.deadline ?: Deadline(nextMidnight())
            edit.putString(PENDING + packageName, "${write(wanted)}$SEPARATOR${deadline.at}$SEPARATOR${deadline.stuckSince}")
        }
        edit.apply()
    }

    @Synchronized
    fun cancelPending(packageName: String) = prefs.edit().remove(PENDING + packageName).apply()

    private fun applyDueChanges() {
        val now = clock.now()
        val elapsed = clock.elapsed()
        for (name in keys(PENDING)) {
            val parts = prefs.getString(PENDING + name, null)?.split(SEPARATOR) ?: continue
            val old = Deadline(parts[3].toLong(), parts[4].toLong())
            val next = old.check(now, elapsed)
            val value = parts.take(3).joinToString(SEPARATOR)
            when {
                next == null -> {
                    val edit = prefs.edit().remove(PENDING + name)
                    if ((readLimit(value) ?: Limit()).isNone) edit.remove(LIMIT + name)
                    else edit.putString(LIMIT + name, value)
                    edit.apply()
                }
                next != old -> prefs.edit()
                    .putString(PENDING + name, "$value$SEPARATOR${next.at}$SEPARATOR${next.stuckSince}").apply()
            }
        }
        for (name in keys(ADDING)) {
            val old = readDeadline(prefs.getString(ADDING + name, null)) ?: continue
            val next = old.check(now, elapsed)
            when {
                next == null -> prefs.edit().remove(ADDING + name)
                    .putStringSet(EMERGENCY, storedEmergency() + name).apply()
                next != old -> prefs.edit().putString(ADDING + name, write(next)).apply()
            }
        }
    }

    // --- emergency apps ---

    /** First setup is over for good once this is stored; the app never removes it. */
    val setupFinished: Boolean get() = prefs.getBoolean(SETUP_DONE, false)

    fun finishSetup() {
        if (!setupFinished) prefs.edit().putBoolean(SETUP_DONE, true).apply()
    }

    /** Stores the starting list the first time only. */
    @Synchronized
    fun seedEmergencyApps(apps: () -> Set<String>) {
        if (prefs.contains(EMERGENCY)) return
        prefs.edit().putStringSet(EMERGENCY, apps()).apply()
    }

    @Synchronized
    fun emergencyApps(): Set<String> {
        applyDueChanges()
        return storedEmergency()
    }

    @Synchronized
    fun pendingEmergencyApps(): Set<String> {
        applyDueChanges()
        return keys(ADDING)
    }

    /** At once during first setup, otherwise from midnight. */
    @Synchronized
    fun addEmergencyApp(packageName: String) {
        if (packageName in emergencyApps()) return
        if (!setupFinished) {
            prefs.edit().putStringSet(EMERGENCY, storedEmergency() + packageName).apply()
        } else if (!prefs.contains(ADDING + packageName)) {
            prefs.edit().putString(ADDING + packageName, write(Deadline(nextMidnight()))).apply()
        }
    }

    /** Removing is stricter, so it is immediate. Also cancels a waiting addition. */
    @Synchronized
    fun removeEmergencyApp(packageName: String) {
        prefs.edit()
            .putStringSet(EMERGENCY, storedEmergency() - packageName)
            .remove(ADDING + packageName)
            .apply()
    }

    private fun storedEmergency(): Set<String> = prefs.getStringSet(EMERGENCY, emptySet()).orEmpty()

    // --- emergency uses ---

    @Synchronized
    fun emergencyUsesLeft(): Int = MAX_EMERGENCY_USES - usesToday().second

    /** Counts one use, unless today's are all gone. */
    @Synchronized
    fun spendEmergencyUse(): Boolean {
        val (deadline, used) = usesToday()
        if (used >= MAX_EMERGENCY_USES) return false
        prefs.edit().putString(USES, "${used + 1}$SEPARATOR${write(deadline)}").apply()
        return true
    }

    private fun usesToday(): Pair<Deadline, Int> {
        val parts = prefs.getString(USES, null)?.split(SEPARATOR, limit = 2)
        val old = parts?.let { readDeadline(it[1]) }
        val next = old?.check(clock.now(), clock.elapsed())
            ?: return Deadline(nextMidnight()) to 0
        if (next != old) prefs.edit().putString(USES, "${parts[0]}$SEPARATOR${write(next)}").apply()
        return next to parts[0].toInt()
    }

    // --- time and openings ---

    @Synchronized
    fun usage(packageName: String): Usage = record(packageName).usage

    /** True when the app may not be opened again today; [Seal.TIME] wins. */
    @Synchronized
    fun sealOf(packageName: String): Seal? {
        val limit = limitFor(packageName) ?: return null
        val usage = usage(packageName)
        return when {
            limit.minutes != null && usage.usedMillis >= limit.minutes * MINUTE -> Seal.TIME
            limit.opens != null && usage.opens >= limit.opens && !isSameVisit(packageName) -> Seal.OPENS
            else -> null
        }
    }

    fun anySealed(): Boolean = limitedApps().any { sealOf(it) != null }

    /** Coming back within 30 seconds is the same opening. */
    @Synchronized
    fun isSameVisit(packageName: String): Boolean {
        if (front == packageName) return true
        val seen = prefs.getLong(VISIT + packageName, -1L)
        return seen >= 0 && clock.elapsed() - seen in 0..RETURN_MILLIS
    }

    /** The limited app being timed, if one is in front. */
    val timing: String? @Synchronized get() = front

    /** [packageName] is in front, the screen is on, and it is allowed to be used. */
    @Synchronized
    fun seen(packageName: String) {
        count()
        if (limitFor(packageName) == null) {
            leave()
            return
        }
        if (front != packageName) {
            val returning = isSameVisit(packageName)
            leave()
            if (!returning) open(packageName)
            front = packageName
            frontSeenAt = clock.elapsed()
            save(packageName)
        } else if (clock.elapsed() - savedAt >= SAVE_EVERY_MILLIS) {
            save(packageName)
        }
    }

    /** Nothing limited is in front: screen off, locked, or an app was blocked. */
    @Synchronized
    fun away() {
        count()
        leave()
    }

    /** The user waited out the pause and chose to open the app. */
    @Synchronized
    fun passPause(packageName: String) {
        away()
        if (!isSameVisit(packageName)) open(packageName)
        prefs.edit().putLong(VISIT + packageName, clock.elapsed()).apply()
        save(packageName)
    }

    /** Whole minutes left of the time limit, rounded up; null without one. */
    @Synchronized
    fun minutesLeft(packageName: String): Long? {
        val minutes = limitFor(packageName)?.minutes ?: return null
        val left = minutes * MINUTE - usage(packageName).usedMillis
        return (left.coerceAtLeast(0) + MINUTE - 1) / MINUTE
    }

    /** True once a day, when five minutes or less are left. */
    @Synchronized
    fun takeWarning(packageName: String): Boolean {
        val minutes = limitFor(packageName)?.minutes ?: return false
        val record = record(packageName)
        val left = minutes * MINUTE - record.usage.usedMillis
        if (record.usage.warned || left <= 0 || left > WARN_MILLIS) return false
        record.usage = record.usage.copy(warned = true)
        save(packageName)
        return true
    }

    /** Adds time the service did not see, as reported by Android's usage records. */
    @Synchronized
    fun addMissedTime(packageName: String, millis: Long) {
        if (millis <= 0) return
        val record = record(packageName)
        record.usage = record.usage.copy(usedMillis = record.usage.usedMillis + millis)
        save(packageName)
    }

    /** The moment up to which time has been counted, and the start of today. */
    fun countedUpTo(): Long = prefs.getLong(COUNTED_UP_TO, 0L)

    fun startOfToday(): Long =
        Instant.ofEpochMilli(clock.now()).atZone(clock.zone()).toLocalDate()
            .atStartOfDay(clock.zone()).toInstant().toEpochMilli()

    fun markCounted() = prefs.edit().putLong(COUNTED_UP_TO, clock.now()).apply()

    private fun open(packageName: String) {
        val record = record(packageName)
        record.usage = record.usage.copy(opens = record.usage.opens + 1)
    }

    private fun leave() {
        front?.let {
            prefs.edit().putLong(VISIT + it, frontSeenAt).apply()
            save(it)
        }
        front = null
    }

    /** Credits the app in front with the time since it was last seen. */
    private fun count() {
        val name = front ?: return
        val elapsed = clock.elapsed()
        // A long gap means we were not watching; it is not evidence of use.
        var passed = (elapsed - frontSeenAt).coerceIn(0, LONGEST_GAP_MILLIS)
        frontSeenAt = elapsed
        val record = record(name)
        // Time before midnight belongs to yesterday. A clock showing an earlier
        // day than the record's has been set back, and the time still counts.
        val sinceStart = clock.now() - record.dayStart
        if (sinceStart >= 0) passed = minOf(passed, sinceStart)
        record.usage = record.usage.copy(usedMillis = record.usage.usedMillis + passed)
    }

    private fun record(packageName: String): Record {
        val now = clock.now()
        val record = records[packageName] ?: load(packageName)
        val next = record?.deadline?.check(now, clock.elapsed())
        if (record == null || next == null) {
            return Record(Deadline(nextMidnight()), startOfToday(), Usage()).also {
                records[packageName] = it
            }
        }
        if (next != record.deadline) {
            record.deadline = next
            records[packageName] = record
            save(packageName)
        }
        records[packageName] = record
        return record
    }

    private fun load(packageName: String): Record? {
        val parts = prefs.getString(USAGE + packageName, null)?.split(SEPARATOR) ?: return null
        return Record(
            Deadline(parts[0].toLong(), parts[1].toLong()),
            parts[2].toLong(),
            Usage(parts[3].toLong(), parts[4].toInt(), parts[5].toBoolean())
        )
    }

    private fun save(packageName: String) {
        val record = records[packageName] ?: return
        val usage = record.usage
        savedAt = clock.elapsed()
        val edit = prefs.edit().putString(
            USAGE + packageName,
            listOf(
                record.deadline.at, record.deadline.stuckSince, record.dayStart,
                usage.usedMillis, usage.opens, usage.warned
            ).joinToString(SEPARATOR)
        ).putLong(COUNTED_UP_TO, clock.now())
        if (front == packageName) edit.putLong(VISIT + packageName, frontSeenAt)
        edit.apply()
    }

    private fun nextMidnight(): Long =
        Instant.ofEpochMilli(clock.now()).atZone(clock.zone()).toLocalDate()
            .plusDays(1).atStartOfDay(clock.zone()).toInstant().toEpochMilli()

    private fun keys(prefix: String): Set<String> =
        prefs.all.keys.filter { it.startsWith(prefix) }.map { it.removePrefix(prefix) }.toSet()

    private fun write(limit: Limit) =
        listOf(limit.minutes ?: "", limit.opens ?: "", limit.pause).joinToString(SEPARATOR)

    private fun readLimit(value: String?): Limit? {
        val parts = value?.split(SEPARATOR) ?: return null
        return Limit(parts[0].toIntOrNull(), parts[1].toIntOrNull(), parts[2].toBoolean())
            .takeUnless { it.isNone }
    }

    private fun write(deadline: Deadline) = "${deadline.at}$SEPARATOR${deadline.stuckSince}"

    private fun readDeadline(value: String?): Deadline? =
        value?.split(SEPARATOR)?.let { Deadline(it[0].toLong(), it[1].toLong()) }

    companion object {
        const val PREFS_NAME = "SeastoneLimits"

        private var instance: Limits? = null
        private var owner: Context? = null

        /** One per process, so that the service and the screens count together. */
        @Synchronized
        fun get(context: Context): Limits {
            val app = context.applicationContext
            instance?.let { if (owner === app) return it }
            val state by lazy { FocusState.get(app) }
            val limits = Limits(app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE), object : DayClock {
                override fun now() = state.now()
                override fun zone() = TimeSource.System.zone()
                override fun elapsed() = SystemClock.elapsedRealtime()
            })
            instance = limits
            owner = app
            limits.seedEmergencyApps { DefaultEmergencyApps.find(app) }
            return limits
        }
        const val MAX_EMERGENCY_USES = 3
        const val RETURN_MILLIS = 30_000L
        const val WARN_MILLIS = 5 * 60_000L
        const val SAVE_EVERY_MILLIS = 5_000L
        const val LONGEST_GAP_MILLIS = 15_000L
        private const val MINUTE = 60_000L
        private const val SEPARATOR = "|"
        private const val LIMIT = "limit:"
        private const val PENDING = "pending:"
        private const val USAGE = "usage:"
        private const val VISIT = "visit:"
        private const val ADDING = "adding:"
        private const val EMERGENCY = "emergency_apps"
        private const val USES = "emergency_uses"
        private const val SETUP_DONE = "setup_finished"
        private const val COUNTED_UP_TO = "counted_up_to"
    }
}
