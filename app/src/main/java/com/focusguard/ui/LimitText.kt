package com.focusguard.ui

import com.focusguard.focus.Limit

/** A limit in a few plain words. */
object LimitText {
    fun of(limit: Limit): String {
        val parts = listOfNotNull(
            limit.minutes?.let { "$it minutes a day" },
            limit.opens?.let { if (it == 1) "1 opening a day" else "$it openings a day" },
            "Pause first".takeIf { limit.pause }
        )
        return if (parts.isEmpty()) "No limit" else parts.joinToString(", ")
    }
}
