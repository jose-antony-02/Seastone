package com.joseantony.seastone.focus

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import java.time.DayOfWeek
import java.time.Instant

/** The time, as the seals see it. */
interface SealClock : DayClock {
    /** How many times the phone has started. */
    fun boot(): Int
}

/**
 * Keeps each app's [SealPlan] and applies the choices made for it, together with
 * its daily limit. A plan that cannot be read counts as none: the app opens.
 */
class Seals(
    private val prefs: SharedPreferences,
    private val clock: SealClock,
    private val limits: Limits
) {
    // --- reading ---

    @Synchronized
    fun plan(packageName: String): SealPlan {
        val stored = try {
            read(packageName)
        } catch (e: RuntimeException) {
            Log.e(TAG, "Could not read a seal", e)
            return SealPlan()
        }
        val due = stored.due(clock.now(), clock.elapsed())
        if (due != stored) write(packageName, due)
        return due
    }

    /** Every app with a seal or set times. */
    @Synchronized
    fun apps(): Set<String> = prefs.all.keys
        .filter { it.startsWith(SEAL) || it.startsWith(TIMES) || it.startsWith(OLD) }
        .map { it.substringAfter(':') }
        .toSet()
        .filter { !plan(it).isEmpty }
        .toSet()

    fun shut(packageName: String): Shut? = plan(packageName).shut(clock.now(), clock.zone())

    fun anyShut(): Boolean = apps().any { shut(it) != null }

    fun nextChange(): Long? =
        apps().mapNotNull { plan(it).nextChange(clock.now(), clock.zone()) }.minOrNull()

    /** A daily limit that will still be there after midnight. */
    fun futureLimit(packageName: String): Limit? {
        val pending = limits.pendingFor(packageName)
        return if (pending != null) pending.limit.takeUnless { it.isNone } else limits.limitFor(packageName)
    }

    /** The choice to show for an app. */
    fun choice(packageName: String): Choice = plan(packageName).choice(futureLimit(packageName) != null)

    // --- choosing ---

    /** One app is sealed until it is unsealed. */
    @Synchronized
    fun seal(packageName: String) = sealOne(packageName)

    /** Seals them all, to be undone together. */
    @Synchronized
    fun sealAll(packages: Set<String>) {
        val at = clock.elapsed()
        val sealed = packages.filter { sealOne(it, at) }
        if (sealed.isNotEmpty()) {
            prefs.edit().putString(UNDO_ALL, "$at|${clock.boot()}|${sealed.joinToString(",")}").apply()
        }
    }

    /** Seals them without an undo: for carrying over an older version's seal. */
    @Synchronized
    fun sealQuietly(packages: Set<String>) = packages.forEach { write(it, plan(it).seal()) }

    /** Whether this call sealed it: an app already sealed is left as it is. */
    private fun sealOne(packageName: String, at: Long = clock.elapsed()): Boolean {
        val plan = plan(packageName)
        if (plan.sealedForGood) return false
        write(packageName, plan.seal())
        // Cancelling a wait is not a new seal, so it cannot be undone.
        if (plan.sealed) return false
        putUndo(packageName, UndoMark(at, clock.boot(), plan.sealed, plan.sealEnds))
        return true
    }

    /** Asks for the seal to end; it does at midnight. */
    @Synchronized
    fun unseal(packageName: String) {
        write(packageName, plan(packageName).unsealAt(nextMidnight()))
        forgetUndo(packageName)
    }

    @Synchronized
    fun setTimes(packageName: String, times: SetTimes) {
        limits.setLimit(packageName, Limit())
        write(packageName, plan(packageName).choose(Choice.SET_TIMES, nextMidnight(), times))
        forgetUndo(packageName)
    }

    /** A daily limit, or none at all, which is Open. */
    @Synchronized
    fun setLimit(packageName: String, limit: Limit) {
        limits.setLimit(packageName, limit)
        val choice = if (limit.isNone) Choice.OPEN else Choice.LIMIT
        write(packageName, plan(packageName).choose(choice, nextMidnight()))
        forgetUndo(packageName)
    }

    fun open(packageName: String) = setLimit(packageName, Limit())

    // --- undo ---

    /** Seconds for which sealing this app can still be taken back; 0 when not. */
    @Synchronized
    fun undoSeconds(packageName: String): Int =
        readUndo(packageName)?.secondsLeft(clock.elapsed(), clock.boot()) ?: 0

    @Synchronized
    fun undo(packageName: String) {
        val mark = readUndo(packageName) ?: return
        if (mark.secondsLeft(clock.elapsed(), clock.boot()) > 0) {
            write(packageName, mark.restore(plan(packageName)))
        }
        forgetUndo(packageName)
    }

    @Synchronized
    fun undoAllSeconds(): Int = lastSealAll().maxOfOrNull { undoSeconds(it) } ?: 0

    @Synchronized
    fun undoAll() {
        lastSealAll().forEach { undo(it) }
        prefs.edit().remove(UNDO_ALL).apply()
    }

    /** The apps of the last Seal all whose seal is still that one. */
    private fun lastSealAll(): List<String> {
        val parts = prefs.getString(UNDO_ALL, null)?.split('|') ?: return emptyList()
        if (parts.size != 3) return emptyList()
        return parts[2].split(',').filter { name ->
            val mark = readUndo(name)
            mark != null && mark.elapsed.toString() == parts[0] && mark.boot.toString() == parts[1]
        }
    }

    private fun putUndo(packageName: String, mark: UndoMark) {
        val ending = mark.wasEnding
        prefs.edit().putString(
            UNDO + packageName,
            "${mark.elapsed}|${mark.boot}|${mark.wasSealed}|${ending?.at ?: ""}|${ending?.stuckSince ?: ""}"
        ).apply()
    }

    private fun readUndo(packageName: String): UndoMark? = try {
        prefs.getString(UNDO + packageName, null)?.split('|')?.let { parts ->
            UndoMark(
                parts[0].toLong(), parts[1].toInt(), parts[2].toBoolean(),
                parts[3].toLongOrNull()?.let { Deadline(it, parts[4].toLong()) }
            )
        }
    } catch (e: RuntimeException) {
        Log.e(TAG, "Could not read an undo", e)
        null
    }

    private fun forgetUndo(packageName: String) = prefs.edit().remove(UNDO + packageName).apply()

    // --- storing ---

    private fun read(packageName: String): SealPlan {
        val seal = prefs.getString(SEAL + packageName, null)?.split('|')
        return SealPlan(
            sealed = seal != null,
            sealEnds = seal?.takeIf { it.size == 2 }?.let { Deadline(it[0].toLong(), it[1].toLong()) },
            times = prefs.getString(TIMES + packageName, null)?.let { readTimes(it.split(',')) },
            old = prefs.getString(OLD + packageName, null).orEmpty().split(';').filter { it.isNotEmpty() }
                .map { entry ->
                    val parts = entry.split(',')
                    OldTimes(readTimes(parts), Deadline(parts[3].toLong(), parts[4].toLong()))
                }
        )
    }

    private fun write(packageName: String, plan: SealPlan) {
        val edit = prefs.edit()
        fun put(key: String, value: String?) {
            if (value == null) edit.remove(key + packageName) else edit.putString(key + packageName, value)
        }
        put(SEAL, when {
            !plan.sealed -> null
            plan.sealEnds == null -> "on"
            else -> "${plan.sealEnds.at}|${plan.sealEnds.stuckSince}"
        })
        put(TIMES, plan.times?.let(::write))
        put(OLD, plan.old.joinToString(";") { "${write(it.times)},${it.until.at},${it.until.stuckSince}" }
            .ifEmpty { null })
        edit.apply()
    }

    private fun write(times: SetTimes) =
        "${times.from},${times.to},${times.days.sumOf { 1 shl it.ordinal }}"

    private fun readTimes(parts: List<String>): SetTimes {
        val mask = parts[2].toInt()
        return SetTimes(
            parts[0].toInt(), parts[1].toInt(),
            DayOfWeek.values().filter { mask and (1 shl it.ordinal) != 0 }.toSet()
        )
    }

    private fun nextMidnight(): Long =
        Instant.ofEpochMilli(clock.now()).atZone(clock.zone()).toLocalDate()
            .plusDays(1).atStartOfDay(clock.zone()).toInstant().toEpochMilli()

    companion object {
        const val PREFS_NAME = "SeastoneSeals"
        private const val TAG = "Seals"
        private const val SEAL = "seal:"
        private const val TIMES = "times:"
        private const val OLD = "old:"
        private const val UNDO = "undo:"
        private const val UNDO_ALL = "undo_all"

        private var instance: Seals? = null
        private var owner: Context? = null

        @Synchronized
        fun get(context: Context): Seals {
            val app = context.applicationContext
            instance?.let { if (owner === app) return it }
            // Made first: it carries over what an older version stored.
            val state = FocusState.get(app)
            val seals = Seals(app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE), object : SealClock {
                override fun now() = state.now()
                override fun zone() = TimeSource.System.zone()
                override fun elapsed() = SystemClock.elapsedRealtime()
                override fun boot() = Settings.Global.getInt(app.contentResolver, Settings.Global.BOOT_COUNT, 0)
            }, Limits.get(app))
            instance = seals
            owner = app
            return seals
        }
    }
}
