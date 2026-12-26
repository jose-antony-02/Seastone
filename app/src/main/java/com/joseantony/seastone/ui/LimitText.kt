package com.joseantony.seastone.ui

import com.joseantony.seastone.focus.Limit
import com.joseantony.seastone.focus.counted

/** A limit in a few plain words. */
object LimitText {
    fun of(limit: Limit): String {
        val parts = listOfNotNull(
            limit.minutes?.let { "${counted(it, "minute")} a day" },
            limit.opens?.let { "${counted(it, "opening")} a day" },
            "Pause first".takeIf { limit.pause }
        )
        return if (parts.isEmpty()) "No limit" else parts.joinToString(", ")
    }
}
