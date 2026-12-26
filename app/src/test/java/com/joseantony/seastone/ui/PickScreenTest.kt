package com.joseantony.seastone.ui

import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.joseantony.seastone.MainActivity
import com.joseantony.seastone.tap
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A row's tick must follow the data and change only when that row is tapped. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PickScreenTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val toggles = mutableListOf<String>()
    private val rows = listOf(PickRow("a", "A", null, true), PickRow("b", "B", null, false))

    private fun show() {
        Robolectric.buildActivity(MainActivity::class.java).setup().get().setContent {
            PickScreen(rows, "", null, "", 0, {}, { name, on -> toggles += "$name=$on" }, {}, {})
        }
        compose.waitForIdle()
    }

    @Test fun drawingTheRowsNeverChangesTicks() {
        show()
        compose.onNodeWithTag("app:a").assertIsOn()
        compose.onNodeWithTag("app:b").assertIsOff()
        assertEquals(emptyList<String>(), toggles)
    }

    @Test fun aSearchWithNoMatchSaysSo() {
        Robolectric.buildActivity(MainActivity::class.java).setup().get().setContent {
            PickScreen(emptyList(), "", null, "zzz", 0, {}, { _, _ -> }, {}, {})
        }
        compose.onNodeWithText("No app with that name.").assertExists()
    }

    @Test fun tappingARowTogglesOnlyThatApp() {
        show()
        compose.tap("app:b")
        assertEquals(listOf("b=true"), toggles)
    }
}
