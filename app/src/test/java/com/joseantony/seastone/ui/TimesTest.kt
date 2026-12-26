package com.joseantony.seastone.ui

import com.joseantony.seastone.app
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** "10 PM" must never be split across two lines. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TimesTest {
    @Test fun timesHaveNoSpaceThatCanBreak() {
        val texts = listOf(Times.minuteOfDay(app, 22 * 60), Times.duration(205 * 60_000L), Times.duration(0))
        texts.forEach { assertFalse(it, ' ' in it) }
    }
}
