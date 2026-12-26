package com.joseantony.seastone.focus

/**
 * A moment something is due, such as the next midnight. It is an instant, so
 * changing time zone does not move it. If it is ever more than a day ahead, the
 * clock has been turned back, and a day of real running time ends it instead, so
 * that a wrong clock can never hold anything for longer than that.
 */
data class Deadline(val at: Long, val stuckSince: Long = NOT_STUCK) {

    /** Returns the deadline to keep, or null once it has passed. */
    fun check(now: Long, elapsed: Long): Deadline? {
        if (now >= at) return null
        if (at - now <= LONGEST_DAY) return if (stuckSince == NOT_STUCK) this else copy(stuckSince = NOT_STUCK)
        // Elapsed time restarts at a reboot, so start counting again then.
        if (stuckSince == NOT_STUCK || stuckSince > elapsed) return copy(stuckSince = elapsed)
        return if (elapsed - stuckSince >= DAY) null else this
    }

    companion object {
        const val NOT_STUCK = -1L
        const val DAY = 24 * 60 * 60_000L
        /** A day is 25 hours long when the clocks go back. */
        const val LONGEST_DAY = 25 * 60 * 60_000L
    }
}
