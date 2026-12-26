package com.joseantony.seastone

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.joseantony.seastone.focus.FocusState
import com.joseantony.seastone.ui.NightSealActivity
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals

/** Night seal's own page. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NightPageTest {
    @get:org.junit.Rule val compose = createEmptyComposeRule()

    private val state get() = FocusState.get(app)

    @Before fun setUp() {
        freshDatabase()
        state.setProtection(false)
    }

    private fun page() = Robolectric.buildActivity(NightSealActivity::class.java).setup()

    @Test fun offUntilSwitchedOn() {
        page()
        compose.onNodeWithTag("btnNightToggle").assertIsOff()
    }

    @Test fun nothingCanChangeWhileItRuns() {
        state.setNightSchedule(minuteFromNow(-60), minuteFromNow(60))
        state.setNightEnabled(true)
        page()
        listOf("btnNightToggle", "btnNightTest", "time:Sleep", "time:Wake").forEach {
            compose.onNodeWithTag(it).assertIsNotEnabled()
        }
    }

    @Test fun theNextStartIsSaidInWords() {
        val zone = ZoneId.of("Europe/London")
        fun at(text: String) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()
        val now = at("2026-03-09T12:00")
        assertEquals("Starts tonight at 10 PM", NightSealActivity.startsAt("10 PM", at("2026-03-09T22:00"), now, zone))
        assertEquals("Starts today at 1 PM", NightSealActivity.startsAt("1 PM", at("2026-03-09T13:00"), now, zone))
        assertEquals("Starts tomorrow at 1 AM", NightSealActivity.startsAt("1 AM", at("2026-03-10T01:00"), now, zone))
    }
}
