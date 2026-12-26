package com.joseantony.seastone.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** Sentences built from numbers must read well for small numbers too. */
class WordingTest {
    @Test fun anAppHardlyUsedIsNotAboutLessThanAMinute() {
        assertEquals("Less\u00a0than\u00a01\u00a0min a day", dailyUse(0))
        assertEquals("About 12\u00a0min a day", dailyUse(12))
    }

    @Test fun aLowerLimitIsOnlyAdvisedWhenThereIsRoomForOne() {
        assertEquals("You use it less than 1 minute a day now.", usageAdvice(0))
        assertEquals("You use it about 1 minute a day now.", usageAdvice(1))
        assertEquals("You use it about 5 minutes a day now.", usageAdvice(5))
        assertEquals("You use it about 6 minutes a day now. A limit well below that works best.", usageAdvice(6))
    }
}
