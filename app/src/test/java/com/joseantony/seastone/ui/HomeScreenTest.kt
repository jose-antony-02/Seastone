package com.joseantony.seastone.ui

import androidx.activity.compose.setContent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import com.joseantony.seastone.MainActivity
import com.joseantony.seastone.tap
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Everything the old menu reached is reachable, and sealing needs a hold. */
@RunWith(RobolectricTestRunner::class)
// A phone sized screen and real graphics: touching a hexagon needs both.
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp")
class HomeScreenTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val done = mutableListOf<String>()
    private val actions = HomeActions(
        openApp = { done += "app $it" }, sealAll = { done += "seal" }, holdHint = { done += "hint" },
        week = { done += "week" }, night = { done += "night" }, settings = { done += "settings" }, emergency = { done += "emergency" }
    )

    private fun show() {
        val home = Home.Stones(listOf(AppStone("a", "A", "8 min")), null, null, true)
        Robolectric.buildActivity(MainActivity::class.java).setup().visible().get()
            .setContent { HomeScreen(home, actions) }
        compose.waitForIdle()
    }

    @Test fun weekSettingsEmergencyAndAnAppAreReachable() {
        show()
        listOf("linkWeek", "linkSettings", "btnEmergency", "stone:a", "btnNightBanner").forEach { compose.tap(it) }
        assertEquals(listOf("week", "settings", "emergency", "app a", "night"), done)
    }

    @Test fun appsCanStillBeAddedWhileSealed() {
        Robolectric.buildActivity(MainActivity::class.java).setup().visible().get().setContent {
            HomeScreen(
                Home.AllSealed("10 PM", "1 h", listOf("a" to "A"), true, true),
                HomeActions(addApp = { done += "add" })
            )
        }
        compose.tap("btnAddApp")
        assertEquals(listOf("add"), done)
    }

    @Test fun aTapOnlyExplainsAndAHoldSeals() {
        show()
        compose.tap("btnSealAll")
        compose.onNodeWithTag("btnSealAll").performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(2_000)
        compose.onNodeWithTag("btnSealAll").performTouchInput { up() }
        compose.waitForIdle()
        assertEquals(listOf("hint", "seal"), done)
    }
}
