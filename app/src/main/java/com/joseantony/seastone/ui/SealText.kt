package com.joseantony.seastone.ui

import android.content.Context
import com.joseantony.seastone.focus.SetTimes
import java.time.DayOfWeek

/** Set times in words. */
object SealText {
    fun dayName(day: DayOfWeek) =
        day.name.lowercase().replaceFirstChar { it.uppercase() }

    /** "every day", "Monday to Friday", "Monday, Wednesday". */
    fun days(days: Set<DayOfWeek>): String {
        val week = DayOfWeek.values().toList()
        if (days.size == week.size) return "every day"
        // Three or more in a row read as a range, also across the weekend.
        val starts = days.filter { it.minus(1) !in days }
        if (days.size >= 3 && starts.size == 1) {
            val first = starts.single()
            return "${dayName(first)} to ${dayName(first.plus(days.size - 1L))}"
        }
        return week.filter { it in days }.joinToString(", ") { dayName(it) }
    }

    /** "9 AM to 6 PM". */
    fun window(context: Context, times: SetTimes) =
        "${Times.minuteOfDay(context, times.from)} to ${Times.minuteOfDay(context, times.to)}"

    /** What the set times page promises, for the times being picked. */
    fun promise(context: Context, from: Int, to: Int, days: Set<DayOfWeek>): String {
        if (from == to) return "Pick two different times."
        if (days.isEmpty()) return "Pick at least one day."
        val nextDay = if (to < from) " the next day" else ""
        return "It seals by itself at ${Times.minuteOfDay(context, from)} and opens at " +
            "${Times.minuteOfDay(context, to)}$nextDay, ${days(days)}. You never have to press anything."
    }
}
