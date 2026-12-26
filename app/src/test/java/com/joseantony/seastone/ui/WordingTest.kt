package com.joseantony.seastone.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** Sentences built from numbers must read well for small numbers too. */
class WordingTest {
    @Test fun anAppHardlyUsedIsNotAboutLessThanAMinute() {
        assertEquals("Less\u00a0than\u00a01\u00a0min a day", dailyUse(0))
        assertEquals("About 12\u00a0min a day", dailyUse(12))
    }
}
