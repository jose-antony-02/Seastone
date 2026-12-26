package com.joseantony.seastone.ui

import android.content.Context
import android.text.format.DateFormat
import java.util.Date

/** Times in a few characters: "10 PM" where the phone uses AM and PM, else "22:00". */
object Times {
    fun clock(context: Context, at: Long): String {
        val text = DateFormat.getTimeFormat(context).format(Date(at))
        return if (DateFormat.is24HourFormat(context)) text else text.replace(":00", "")
    }

    fun minuteOfDay(context: Context, minute: Int): String {
        val day = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, minute / 60)
            set(java.util.Calendar.MINUTE, minute % 60)
        }
        return clock(context, day.timeInMillis)
    }

    /** "3 h 25 min", "25 min", "less than 1 min". */
    fun duration(millis: Long): String {
        val minutes = (millis + 59_999) / 60_000
        return when {
            minutes <= 0 -> "less than 1 min"
            minutes < 60 -> "$minutes min"
            minutes % 60 == 0L -> "${minutes / 60} h"
            else -> "${minutes / 60} h ${minutes % 60} min"
        }
    }
}
