package com.joseantony.seastone.focus

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.joseantony.seastone.MainActivity
import com.joseantony.seastone.data.AppDatabase

/** Records how long the user was locked, for the statistics. */
interface FocusLog {
    fun isOpen(): Boolean
    fun begin(at: Long)
    fun end(at: Long)
    /** Forgets an open record whose end is unknown. */
    fun discard()
}

/** What the limits and seals of single apps add to the locks. */
interface LockExtras {
    fun anyLimits(): Boolean = false
    /** An app is shut now: sealed, inside its set times or out of allowance. */
    fun anySealed(): Boolean = false
    /** Counts one emergency use; false when today's are all gone. */
    fun spendEmergencyUse(): Boolean = true
    /** A lock has started, so first setup is over. */
    fun lockStarted() = Unit
    /** The next moment a seal or set time starts or ends by itself. */
    fun nextSealChange(): Long? = null
    /** Seals every picked app, for a "Seal all" that was running before an update. */
    fun sealPicked() = Unit

    object None : LockExtras
}

/**
 * The single source of truth for what is locked right now. Everything is derived
 * from stored timestamps and the current time, so the answer stays right after
 * process death, reboot, or a late or missed alarm.
 */
class FocusState(
    private val prefs: SharedPreferences,
    private val time: TimeSource,
    private val log: FocusLog,
    private val extras: LockExtras = LockExtras.None
) {
    private val session = UntilTimestamp(prefs, KEY_SESSION_END)
    /** The locks that block the selected apps. */
    private val reasons: List<LockReason> = listOf(session)
    /** Locks the whole phone, so it is kept apart from the app locks. */
    private val night = NightLock(prefs)

    init {
        endSealAllOfVersion1()
    }

    /**
     * The wall clock, except when it has been moved ahead of network time since
     * the lock was set up: then that jump is taken off again. A correction
     * towards network time is never undone, so this cannot lengthen a lock
     * beyond its true end.
     */
    fun now(): Long {
        val wall = time.now()
        if (!prefs.contains(KEY_CLOCK_BASE)) return wall
        val network = time.network() ?: return wall
        val jump = (wall - network) - maxOf(prefs.getLong(KEY_CLOCK_BASE, 0L), 0L)
        return if (jump > CLOCK_TOLERANCE) wall - jump else wall
    }

    /**
     * How far the clock is from network time, noted only while nothing is locked.
     * Once limits exist the note can only move towards network time, or moving
     * the clock and starting a lock would win a new day.
     */
    fun noteClock() {
        if (isAnyLockActive()) return
        val limited = extras.anyLimits()
        val network = time.network()
        if (network == null) {
            if (!limited) prefs.edit().remove(KEY_CLOCK_BASE).apply()
            return
        }
        val offset = time.now() - network
        val anchored = limited && prefs.contains(KEY_CLOCK_BASE)
        if (!anchored || offset < prefs.getLong(KEY_CLOCK_BASE, 0L)) {
            prefs.edit().putLong(KEY_CLOCK_BASE, offset).apply()
        }
    }

    /** Any lock at all, whether or not an emergency override has paused it. */
    fun isAnyLockActive(): Boolean = isLocked() || nightEndsAt() != null

    /** Whether the user chose to guard the pages that switch Seastone off. */
    val protectionEnabled: Boolean get() = prefs.getBoolean(KEY_PROTECT, false)
    val protectionAsked: Boolean get() = prefs.contains(KEY_PROTECT)

    /** Can always be turned on; cannot be turned off while anything is locked. */
    fun setProtection(enabled: Boolean): Boolean {
        if (!enabled && isProtectingNow()) return false
        prefs.edit().putBoolean(KEY_PROTECT, enabled).apply()
        return true
    }

    /** Protection covers locks, emergency access and apps that are shut. */
    fun isProtectingNow(): Boolean = protectionEnabled && (isAnyLockActive() || extras.anySealed())

    fun nextNightStart(): Long? = night.nextStart(now(), time.zone())

    /** End of the timed session, or null when none is running. */
    fun sessionEndsAt(): Long? = session.activeUntil(now(), time.zone())

    /** End of emergency access, or null when it is not running. */
    fun overrideEndsAt(): Long? {
        val now = now()
        val from = prefs.getLong(KEY_OVERRIDE_FROM, 0L)
        val until = prefs.getLong(KEY_OVERRIDE_UNTIL, 0L)
        // "now >= from" stops a clock turned back from stretching the pause.
        return until.takeIf { now >= from && now < until }
    }

    /** When the last current lock ends, or null when nothing is locked. */
    fun lockedUntil(): Long? {
        val now = now()
        val zone = time.zone()
        return reasons.mapNotNull { it.activeUntil(now, zone) }.maxOrNull()
    }

    fun isLocked(): Boolean = lockedUntil() != null

    /** True while a lock blocks the chosen apps. Emergency access is decided per app. */
    fun isBlockingNow(): Boolean = isLocked()

    val nightEnabled: Boolean get() = night.enabled
    val nightStartMinute: Int get() = night.startMinute
    val nightEndMinute: Int get() = night.endMinute

    /** End of the current Night Lock (schedule or test), or null. */
    fun nightEndsAt(): Long? = night.activeUntil(now(), time.zone())

    fun isNightBlockingNow(): Boolean = nightEndsAt() != null

    /** Whether a schedule of these times would be locking at this moment. */
    fun nightWouldBeActive(start: Int, end: Int): Boolean =
        night.scheduledEnd(now(), time.zone(), start, end) != null

    // While Night Lock is on, even during an override, nothing about it can change.

    fun setNightSchedule(start: Int, end: Int): Boolean {
        if (start == end || nightEndsAt() != null) return false
        night.save(start, end)
        return true
    }

    fun setNightEnabled(enabled: Boolean): Boolean {
        if (nightEndsAt() != null) return false
        if (enabled) noteClock()
        night.saveEnabled(enabled)
        if (enabled) extras.lockStarted()
        return true
    }

    fun startNightTest(): Boolean {
        if (nightEndsAt() != null) return false
        noteClock()
        prefs.edit().remove(KEY_OVERRIDE_FROM).remove(KEY_OVERRIDE_UNTIL).apply()
        night.beginTest(now())
        extras.lockStarted()
        return true
    }

    /** The next moment at which the state changes by itself, or null. */
    fun nextChangeAt(): Long? {
        val now = now()
        val zone = time.zone()
        val ends = reasons.mapNotNull { it.activeUntil(now, zone) }
        val others = listOfNotNull(
            overrideEndsAt(), nightEndsAt(), night.nextStart(now, zone), extras.nextSealChange()
        )
        return (ends + others).minOrNull()
    }

    fun startSession(minutes: Int) {
        noteClock()
        lock(KEY_SESSION_END, now() + minutes * MINUTE)
    }

    fun extendSession(minutes: Int) {
        val end = sessionEndsAt() ?: return
        prefs.edit().putLong(KEY_SESSION_END, end + minutes * MINUTE).apply()
        rememberLockEnd()
    }

    fun stopSession() = unlock(KEY_SESSION_END)

    /** Opens the Emergency apps for a while, if a use is left today. */
    fun startOverride(minutes: Int = OVERRIDE_MINUTES): Boolean {
        if (!canUseEmergency() || !extras.spendEmergencyUse()) return false
        val now = now()
        prefs.edit()
            .putLong(KEY_OVERRIDE_FROM, now)
            .putLong(KEY_OVERRIDE_UNTIL, now + minutes * MINUTE)
            .apply()
        return true
    }

    /** There is something to open, and emergency access is not already running. */
    fun canUseEmergency(): Boolean =
        overrideEndsAt() == null && (isAnyLockActive() || extras.anySealed())

    /** Tidies up after locks that have run out. Safe to call at any time. */
    fun reconcile() {
        if (!isLocked() && log.isOpen()) {
            // Credit time up to when the lock ended, not to when we noticed.
            val ended = prefs.getLong(KEY_LAST_LOCK_END, 0L)
            // Version 1.1 could leave a record open for days; do not count it.
            if (ended == 0L) log.discard() else log.end(minOf(ended, now()))
        }
    }

    private fun lock(key: String, until: Long) {
        reconcile()
        prefs.edit()
            .putLong(key, until)
            .remove(KEY_OVERRIDE_FROM)
            .remove(KEY_OVERRIDE_UNTIL)
            .apply()
        if (!log.isOpen()) log.begin(now())
        rememberLockEnd()
        extras.lockStarted()
    }

    private fun unlock(key: String) {
        // Already run out: keep its real end time rather than "now".
        if (prefs.getLong(key, 0L) <= now()) {
            reconcile()
            return
        }
        prefs.edit().remove(key).apply()
        if (isLocked()) {
            rememberLockEnd()
        } else {
            prefs.edit().putLong(KEY_LAST_LOCK_END, now()).apply()
            reconcile()
        }
    }

    private fun rememberLockEnd() {
        lockedUntil()?.let { prefs.edit().putLong(KEY_LAST_LOCK_END, it).apply() }
    }

    /**
     * Version 1.0's "Seal all" ran until a set time. If it is still running at
     * the update, the picked apps become sealed instead. The keys are removed
     * first, so that this happens once.
     */
    private fun endSealAllOfVersion1() {
        val end = prefs.getLong(KEY_FOCUS_END, 0L)
        if (!prefs.contains(KEY_FOCUS_END) && !prefs.contains(KEY_RESET_HOUR)) return
        val running = end > now()
        prefs.edit().remove(KEY_FOCUS_END).remove(KEY_RESET_HOUR).remove(KEY_RESET_MINUTE).commit()
        if (running) extras.sealPicked()
    }

    companion object {
        const val OVERRIDE_MINUTES = 30
        private const val MINUTE = 60_000L
        private const val CLOCK_TOLERANCE = 5 * MINUTE
        private const val KEY_CLOCK_BASE = "clock_offset_at_lock"
        private const val KEY_PROTECT = "protect_during_locks"
        // Stored by version 1.0.
        private const val KEY_FOCUS_END = "focus_end_at"
        private const val KEY_RESET_HOUR = "reset_hour"
        private const val KEY_RESET_MINUTE = "reset_minute"
        private const val KEY_SESSION_END = "session_end_at"
        private const val KEY_OVERRIDE_FROM = "override_from_at"
        private const val KEY_OVERRIDE_UNTIL = "override_until_at"
        private const val KEY_LAST_LOCK_END = "last_lock_end_at"

        fun get(context: Context, time: TimeSource = TimeSource.System): FocusState = FocusState(
            context.getSharedPreferences(MainActivity.PREFS_NAME, Context.MODE_PRIVATE),
            time,
            AppDatabase.getInstance(context),
            object : LockExtras {
                private val limits get() = Limits.get(context)
                private val seals get() = Seals.get(context)
                // A fault in the limits must not take the locks down with it.
                private fun <T> safely(otherwise: T, action: () -> T): T = try {
                    action()
                } catch (e: RuntimeException) {
                    Log.e("FocusState", "The limits failed", e)
                    otherwise
                }
                override fun anyLimits() =
                    safely(false) { limits.limitedApps().isNotEmpty() } ||
                        safely(false) { seals.apps().isNotEmpty() }
                override fun anySealed() =
                    safely(false) { limits.anySealed() } || safely(false) { seals.anyShut() }
                override fun nextSealChange() = safely(null) { seals.nextChange() }
                override fun sealPicked() = safely(Unit) {
                    val picked = AppDatabase.getInstance(context).getBlockedApps() + limits.limitedApps()
                    seals.sealQuietly(picked.filter { Blocker.canLimit(context, it) }.toSet())
                    limits.finishSetup()
                }
                override fun spendEmergencyUse() = safely(true) { limits.spendEmergencyUse() }
                override fun lockStarted() = safely(Unit) { limits.finishSetup() }
            }
        )
    }
}
