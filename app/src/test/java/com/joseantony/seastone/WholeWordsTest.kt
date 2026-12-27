package com.joseantony.seastone

import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.text.TextLayoutResult
import com.joseantony.seastone.focus.Choice
import com.joseantony.seastone.focus.UsageHistory
import com.joseantony.seastone.ui.AppActions
import com.joseantony.seastone.ui.AppPage
import com.joseantony.seastone.ui.AppScreen
import com.joseantony.seastone.ui.AppStone
import com.joseantony.seastone.ui.Home
import com.joseantony.seastone.ui.HomeActions
import com.joseantony.seastone.ui.HomeScreen
import com.joseantony.seastone.ui.NightEmergency
import com.joseantony.seastone.ui.NightEmergencyScreen
import com.joseantony.seastone.ui.PauseScreen
import com.joseantony.seastone.ui.SessionScreen
import com.joseantony.seastone.ui.SetTimesScreen
import com.joseantony.seastone.ui.TimeActions
import com.joseantony.seastone.ui.TimeScreen
import com.joseantony.seastone.ui.TimeState
import com.joseantony.seastone.ui.Times
import com.joseantony.seastone.ui.TimesForm
import com.joseantony.seastone.ui.Today
import com.joseantony.seastone.ui.UsedApp
import com.joseantony.seastone.ui.WeekScreen
import com.joseantony.seastone.ui.WeekState
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Times, durations and app names never break inside a word, at normal and large
 * text. A time such as "12:15 AM" stays on one line.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
class WholeWordsTest {
    @get:org.junit.Rule val compose = createEmptyComposeRule()

    private val long = "Geschwindigkeitsbegrenzung"
    private val time = "11:45\u00a0PM"
    private val duration = "12\u00a0h\u00a045\u00a0min"

    private fun broken(content: @Composable () -> Unit): List<String> {
        val found = mutableListOf<String>()
        for (scale in listOf(1f, 1.3f, 2f)) {
            RuntimeEnvironment.setFontScale(scale)
            val screen = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
            screen.get().setContent { content() }
            idle(500)
            compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), true)
                .fetchSemanticsNodes().forEach { node ->
                    val results = mutableListOf<TextLayoutResult>()
                    node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
                    results.forEach { result ->
                        val text = result.layoutInput.text.text
                        val midWord = (0 until result.lineCount - 1).any { line ->
                            val end = result.getLineEnd(line)
                            end in 1 until text.length && text[end - 1] !in " \n-" && text[end] !in " \n"
                        }
                        if (midWord) found.add("$text at $scale")
                    }
                }
            screen.pause().stop().destroy()
        }
        return found
    }

    private fun whole(content: @Composable () -> Unit) = assertEquals(emptyList<String>(), broken(content))

    @Test fun nightScreen() = whole { NightScreen("12:15\u00a0AM", "$duration to go", {}, {}, {}) }

    @Test fun nightEmergency() = whole {
        NightEmergencyScreen(NightEmergency(time, duration, listOf("a" to long, "b" to "YouTube Music")), {}, {})
    }

    @Test fun appPageWithALongName() = whole {
        AppScreen(AppPage(long, choice = Choice.OPEN), AppActions())
    }

    @Test fun home() = whole {
        HomeScreen(
            Home.Stones(
                listOf(
                    AppStone("a", "YouTube Music", "Until $time"), AppStone("b", long, "Seals Wednesday"),
                    AppStone("c", "Instagram", "Opens at midnight", 1f, true)
                ),
                "$time to 10:15\u00a0AM", null, false, today = duration
            ),
            HomeActions()
        )
    }

    @Test fun allSealed() = whole {
        HomeScreen(
            Home.AllSealed(time, duration, listOf("a" to long, "b" to "YouTube Music"), true, true),
            HomeActions()
        )
    }

    @Test fun yourTime() = whole {
        val apps = listOf(UsedApp("a", long, 765, 112, 55), UsedApp("b", "YouTube Music", 765, 3, 26))
        TimeScreen(TimeState.Shown(Today(apps, apps), 60, 765), TimeActions())
    }

    @Test fun guess() = whole { TimeScreen(TimeState.Guess(23 * 60 + 45), TimeActions()) }

    @Test fun week() = whole {
        val days = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
        WeekScreen(WeekState(days.map { UsageHistory.Day(it, 1125) }, null, false, 41, 7, 1), {}, {})
    }

    @Test fun setTimes() = whole {
        SetTimesScreen(long, TimesForm(from = 12 * 60 + 45, to = 23 * 60 + 45), {}, {}, {}, {}, {})
    }

    @Test fun timer() = whole { SessionScreen("2:59:59", 180, {}, {}, {}, {}, {}) }

    @Test fun choosingTheTimer() = whole { SessionScreen(null, 180, {}, {}, {}, {}, {}) }

    @Test fun pause() = whole { PauseScreen(long, "You opened it 6 times today.", 7, {}, {}) }

    @Test fun formatsKeepATimeTogether() {
        assertEquals(duration, Times.duration(765 * 60_000L))
    }
}
