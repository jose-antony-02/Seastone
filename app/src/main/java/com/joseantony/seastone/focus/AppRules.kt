package com.joseantony.seastone.focus

/** A daily allowance for one app. Null means no limit of that kind. */
data class Limit(val minutes: Int? = null, val opens: Int? = null, val pause: Boolean = false) {
    val isNone: Boolean get() = minutes == null && opens == null && !pause

    /** The strictest of each part of the two. */
    fun tightenedWith(other: Limit) = Limit(
        listOfNotNull(minutes, other.minutes).minOrNull(),
        listOfNotNull(opens, other.opens).minOrNull(),
        pause || other.pause
    )
}

/** Why a limit keeps an app closed until midnight. */
enum class Seal { TIME, OPENS }

enum class Verdict { ALLOW, LOCKED, SEALED_TIME, SEALED_OPENS, PAUSE }

/** Everything the decision about one app depends on. Night Lock is decided before it. */
data class AppSituation(
    /** Never blockable: phone, keyboard, launcher, emergency apps and so on. */
    val alwaysOpen: Boolean,
    /** Focus Mode or a session is on and the app is on the block list. */
    val locked: Boolean = false,
    /** Emergency access is running and the app is on the Emergency apps list. */
    val emergencyOpen: Boolean = false,
    val seal: Seal? = null,
    /** The app is set to Pause first and this is a new opening. */
    val needsPause: Boolean = false,
    /** A call inside an app, or something ringing. */
    val appCall: Boolean = false
)

object AppRules {
    fun decide(app: AppSituation): Verdict = when {
        app.alwaysOpen || app.emergencyOpen -> Verdict.ALLOW
        app.locked -> Verdict.LOCKED
        // A limit must never cut off a call made in an app.
        app.appCall -> Verdict.ALLOW
        app.seal == Seal.TIME -> Verdict.SEALED_TIME
        app.seal == Seal.OPENS -> Verdict.SEALED_OPENS
        app.needsPause -> Verdict.PAUSE
        else -> Verdict.ALLOW
    }
}
