package com.joseantony.seastone.ui

import android.content.Context
import android.content.pm.PackageManager
import com.joseantony.seastone.focus.Blocker
import com.joseantony.seastone.focus.DeviceSignals
import com.joseantony.seastone.focus.SystemLookups
import com.joseantony.seastone.focus.UsageHistory
import com.joseantony.seastone.focus.counted
import kotlin.math.abs

/** One app's line on "Your time". */
data class UsedApp(
    val packageName: String,
    val name: String,
    val minutes: Long,
    val opens: Int = 0,
    /** Minutes a day on earlier days; null when the phone has no records of any. */
    val usual: Long? = null
)

/** Today's time: the user's apps, and the others used most. */
data class Today(val yours: List<UsedApp>, val others: List<UsedApp>) {
    val total: Long get() = yours.sumOf { it.minutes }

    /** What the user's apps usually take in a day. */
    val usual: Long? get() = yours.mapNotNull { it.usual }.takeIf { it.isNotEmpty() }?.sum()
}

object TimeReport {
    private const val OTHERS = 5
    private const val SAME_MINUTES = 5

    /** "3 h 25 min", "0 min". */
    fun used(minutes: Long): String = if (minutes == 0L) "0\u00a0min" else Times.duration(minutes * 60_000)

    fun label(context: Context, packageName: String): String? = try {
        context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(packageName, 0))
            .toString()
    } catch (e: PackageManager.NameNotFoundException) {
        null // No longer installed.
    }

    /** Apps people open themselves: not the home screen, Seastone or parts of the system. */
    private fun isOwnChoice(context: Context, packageName: String): Boolean =
        packageName != context.packageName && packageName != SystemLookups.get(context).launcher &&
            packageName !in Blocker.keyboards(context) && !DeviceSignals.isSystemPart(packageName) &&
            context.packageManager.getLaunchIntentForPackage(packageName) != null

    fun today(context: Context, days: List<UsageHistory.DayUse>, yours: Set<String>): Today {
        val now = days.last().apps
        fun app(packageName: String): UsedApp? {
            val name = label(context, packageName) ?: return null
            val use = now[packageName] ?: UsageHistory.AppUse()
            return UsedApp(packageName, name, use.minutes, use.opens, UsageHistory.usual(days, packageName))
        }
        val order = compareByDescending<UsedApp> { it.minutes }.thenBy { it.name.lowercase() }
        return Today(
            yours.mapNotNull(::app).sortedWith(order),
            now.keys.filter { it !in yours && now.getValue(it).minutes > 0 && isOwnChoice(context, it) }
                .mapNotNull(::app).sortedWith(order).take(OTHERS)
        )
    }

    /** "10 min less than usual." Empty without records of earlier days. */
    fun comparedToUsual(minutes: Long, usual: Long?): String {
        if (usual == null) return ""
        val more = minutes - usual
        return when {
            abs(more) <= SAME_MINUTES -> "Same as usual."
            more > 0 -> "${used(more)} more than usual."
            else -> "${used(-more)} less than usual."
        }
    }

    fun line(app: UsedApp): String {
        val opened = "Opened ${counted(app.opens, "time")}."
        return "$opened ${comparedToUsual(app.minutes, app.usual)}".trim()
    }

    /** What follows "You guessed 1 h." */
    fun guessResult(guess: Long, real: Long): String {
        val more = real - guess
        return when {
            abs(more) <= SAME_MINUTES -> "Spot on."
            more > 0 -> "It was ${used(more)} more."
            else -> "It was ${used(-more)} less."
        }
    }
}
