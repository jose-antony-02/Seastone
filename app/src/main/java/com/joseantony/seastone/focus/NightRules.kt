package com.joseantony.seastone.focus

/** Everything the night decision depends on, gathered at one moment. */
data class NightSituation(
    val nightBlocking: Boolean,
    val foreground: String?,
    val userUnlocked: Boolean = true,
    val interactive: Boolean = true,
    val keyguardLocked: Boolean = false,
    val callInProgress: Boolean = false,
    val alarmRinging: Boolean = false,
    /** The Night Lock or emergency screen is the one showing. */
    val ownScreenVisible: Boolean = false,
    val emergencyAccess: Boolean = false
)

data class NightApps(
    val ownPackage: String,
    val alwaysAllowed: Set<String>,
    val clocks: Set<String>,
    /** What emergency access adds: the Emergency apps. Never a home screen. */
    val emergencyOpen: Set<String> = emptySet(),
    /** Parts of the system the allowed apps lean on, such as the photo picker. */
    val isHelper: (String) -> Boolean = { false }
)

enum class NightAction { ALLOW, SHOW_SCREEN, LOCK }

object NightRules {
    /**
     * A helper is a part of the system that nobody opens by itself: a system app
     * with no icon. Anything with an icon, and any app the user added, is not one.
     * A home screen has no icon either, but it leads everywhere: never a helper.
     */
    fun isHelper(systemApp: Boolean, hasIcon: Boolean, isHome: Boolean = false): Boolean =
        systemApp && !hasIcon && !isHome

    /** ALLOW whenever in doubt: never trap the user. */
    fun decide(now: NightSituation, apps: NightApps): NightAction {
        val foreground = now.foreground
        return when {
            !now.nightBlocking || !now.userUnlocked || !now.interactive -> NightAction.ALLOW
            // The system lock screen has its own emergency call and shows calls and alarms.
            now.keyguardLocked || now.callInProgress -> NightAction.ALLOW
            foreground == null -> NightAction.ALLOW
            foreground == apps.ownPackage ->
                if (now.ownScreenVisible) NightAction.ALLOW else NightAction.SHOW_SCREEN
            foreground in apps.alwaysAllowed -> NightAction.ALLOW
            now.alarmRinging && foreground in apps.clocks -> NightAction.ALLOW
            now.emergencyAccess &&
                (foreground in apps.emergencyOpen || apps.isHelper(foreground)) -> NightAction.ALLOW
            else -> NightAction.SHOW_SCREEN
        }
    }
}

/**
 * Limits automatic locking, and eases off for a while when something is wrong, so
 * that a fault can never leave the user in a lock loop. A night screen that will
 * not show leads to a weaker guard; an error stops enforcing. Times are monotonic.
 */
class NightGuard {
    private val locks = ArrayDeque<Long>()
    private var lastFailure: Long? = null
    private var suspendedUntil = 0L
    private var weakUntil = 0L

    fun isSuspended(now: Long) = now < suspendedUntil

    fun suspend(now: Long) {
        suspendedUntil = now + SUSPEND_MILLIS
    }

    /** Whether to guard without the night screen: send strangers Home instead. */
    fun isWeak(now: Long) = now < weakUntil

    fun tryLock(now: Long): Boolean {
        if (isSuspended(now)) return false
        while (locks.isNotEmpty() && now - locks.first() >= 60_000) locks.removeFirst()
        if (locks.size >= MAX_LOCKS_PER_MINUTE) return false
        locks.addLast(now)
        return true
    }

    fun screenShown() {
        lastFailure = null
    }

    /**
     * The screen did not appear. Lock the first time. If it fails again soon,
     * guard more weakly for a while: the home screen and the phone app are left
     * usable, so calls always work.
     */
    fun screenFailed(now: Long): NightAction {
        val previous = lastFailure
        lastFailure = now
        if (previous != null && now - previous < FAILURE_WINDOW_MILLIS) {
            weakUntil = now + SUSPEND_MILLIS
            return NightAction.ALLOW
        }
        return if (tryLock(now)) NightAction.LOCK else NightAction.ALLOW
    }

    /** Runs [block]; if it throws, enforcement is suspended (fail open). */
    fun failOpen(now: Long, onError: (RuntimeException) -> Unit = {}, block: () -> Boolean): Boolean =
        try {
            block()
        } catch (e: RuntimeException) {
            suspend(now)
            onError(e)
            false
        }

    companion object {
        const val MAX_LOCKS_PER_MINUTE = 4
        const val FAILURE_WINDOW_MILLIS = 5 * 60_000L
        const val SUSPEND_MILLIS = 10 * 60_000L

        /** Shared by the service and the lock screen. */
        var shared = NightGuard()
    }
}

/**
 * Tells whether an alarm clock has just gone off, including a vibrate-only one.
 * Android only reports the next alarm, so remember it until it has passed.
 */
class AlarmWatch {
    private var pending: Long? = null
    private var fired: Long? = null

    fun update(now: Long, nextAlarm: Long?) {
        pending?.let { if (it <= now) fired = it }
        pending = nextAlarm?.takeIf { it > now }
    }

    fun ringing(now: Long): Boolean = fired?.let { now - it in 0..RINGING_MILLIS } ?: false

    companion object {
        const val RINGING_MILLIS = 10 * 60_000L
    }
}
