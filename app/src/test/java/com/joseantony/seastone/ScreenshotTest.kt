package com.joseantony.seastone

import com.joseantony.seastone.focus.Choice
import com.joseantony.seastone.ui.AppActions
import com.joseantony.seastone.ui.AppPage
import com.joseantony.seastone.ui.AppScreen
import com.joseantony.seastone.ui.SetTimesScreen
import com.joseantony.seastone.ui.TimesForm
import com.joseantony.seastone.ui.NightActions
import com.joseantony.seastone.ui.NightSealScreen
import com.joseantony.seastone.ui.NightState
import com.joseantony.seastone.ui.TimeActions
import com.joseantony.seastone.ui.TimeScreen
import com.joseantony.seastone.ui.TimeState
import com.joseantony.seastone.ui.Today
import com.joseantony.seastone.ui.UsedApp
import com.joseantony.seastone.ui.Permission
import com.joseantony.seastone.ui.SettingsActions
import com.joseantony.seastone.ui.SettingsState
import com.joseantony.seastone.ui.SettingsScreen
import com.joseantony.seastone.ui.SessionScreen
import com.joseantony.seastone.ui.WeekState
import com.joseantony.seastone.ui.WeekScreen
import com.joseantony.seastone.ui.HomeScreen
import com.joseantony.seastone.ui.HomeActions
import com.joseantony.seastone.ui.Home
import com.joseantony.seastone.ui.AppStone
import com.joseantony.seastone.focus.UsageHistory
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import com.joseantony.seastone.ui.EmergencyPlan
import com.joseantony.seastone.ui.NightEmergency
import com.joseantony.seastone.ui.NightEmergencyScreen
import com.joseantony.seastone.ui.EmergencyScreen
import com.joseantony.seastone.ui.PauseScreen
import com.joseantony.seastone.ui.PickScreen
import com.joseantony.seastone.ui.PickRow
import com.joseantony.seastone.ui.LimitScreen
import com.joseantony.seastone.ui.LimitForm
import com.joseantony.seastone.ui.EmergencyRow
import com.joseantony.seastone.ui.EmergencyAppsScreen
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Draws every screen with example data to app/build/screenshots, at the size of
 * the design pictures and again with very large text.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xhdpi")
class ScreenshotTest {
    private fun shoot(name: String, content: @Composable () -> Unit) {
        for ((suffix, scale) in listOf("" to 1f, "-large" to 2f)) {
            RuntimeEnvironment.setFontScale(scale)
            val activity = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get()
            activity.setContent { content() }
            idle(500)
            val view: View = activity.window.decorView
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            val file = File("build/screenshots/$name$suffix.png")
            file.parentFile!!.mkdirs()
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            assertTrue(file.length() > 0)
        }
    }

    @Test fun pick() = shoot("03-pick-apps") {
        PickScreen(
            listOf(
                PickRow("a", "Instagram", "About 52 min a day", true),
                PickRow("b", "YouTube", "About 1 h 10 min a day", true),
                PickRow("c", "Reddit", "About 35 min a day", true),
                PickRow("d", "Games", "About 20 min a day", false),
                PickRow("e", "News", "About 12 min a day", false)
            ),
            "Most used first.", null, "", 3, {}, { _, _ -> }, {}, {}
        )
    }

    @Test fun limit() = shoot("04-daily-limit") {
        LimitScreen(
            "Instagram", LimitForm("30", "10", true),
            "You use it about 52 minutes a day now. A limit well below that works best.",
            null, null, {}, {}, {}, {}
        )
    }

    private fun appPage(page: AppPage) = @Composable { AppScreen(page, AppActions()) }

    @Test fun appChoices() = shoot(
        "14-app-choices",
        appPage(
            AppPage(
                "Instagram", "45 min today, opened 12 times.", "Usually 55 min a day.",
                Choice.LIMIT, "Change the limit: 30 min"
            )
        )
    )

    @Test fun justSealed() = shoot(
        "15-just-sealed",
        appPage(
            AppPage(
                "Instagram", "45 min today, opened 12 times.", "Usually 55 min a day.",
                Choice.SEALED, undoSeconds = 52
            )
        )
    )

    @Test fun unsealAsked() = shoot(
        "16-unseal-asked",
        appPage(AppPage("Instagram", waiting = "After midnight, your 30 minute limit is back."))
    )

    @Test fun setTimes() = shoot("17-set-times") {
        SetTimesScreen("Instagram", TimesForm(), {}, {}, {}, {}, {})
    }

    @Test fun nightSeal() = shoot("18-night-seal") {
        NightSealScreen(NightState(true, "Starts tonight at 10 PM", 22 * 60, 10 * 60, false), NightActions())
    }

    @Test fun guessFirst() = shoot("19-guess-first") { TimeScreen(TimeState.Guess(60), TimeActions()) }

    @Test fun yourTime() = shoot("20-your-time") {
        TimeScreen(
            TimeState.Shown(
                Today(
                    listOf(
                        UsedApp("a", "Instagram", 45, 12, 55), UsedApp("b", "YouTube", 35, 3, 26),
                        UsedApp("c", "Reddit", 20, 6, 21)
                    ),
                    listOf(UsedApp("d", "WhatsApp", 52), UsedApp("e", "Chrome", 31))
                ),
                60, 100
            ),
            TimeActions()
        )
    }

    private fun nightEmergency(name: String, names: List<String>) = shoot(name) {
        NightEmergencyScreen(NightEmergency("11:45\u00a0PM", "29\u00a0min", names.map { it to it }), {}, {})
    }

    @Test fun nightEmergencyOneApp() = nightEmergency("21-night-emergency-1", listOf("Maps"))

    @Test fun nightEmergencyNineApps() = nightEmergency(
        "21-night-emergency-9",
        listOf("Clock", "Gallery", "Gmail", "Maps", "Messages", "Music", "Notes", "Photos", "WhatsApp")
    )

    @Test fun nightEmergencyLongNames() = nightEmergency(
        "21-night-emergency-long",
        listOf("YouTube Music", "Geschwindigkeitsbegrenzung", "Google Maps Navigation")
    )

    @Test fun emergencyApps() = shoot("10-emergency-apps") {
        EmergencyAppsScreen(
            listOf(
                EmergencyRow("a", "Gallery", "Opens in an emergency", true),
                EmergencyRow("b", "Gmail", "Opens in an emergency", true),
                EmergencyRow("c", "Maps", "Opens in an emergency", true),
                EmergencyRow("d", "WhatsApp", "Added. Starts tomorrow", true),
                EmergencyRow("e", "Chrome", "Stays sealed", false)
            ),
            false, false, { _, _ -> }, {}, {}, {}
        )
    }

    @Test fun home() = shoot("05-home") {
        HomeScreen(
            Home.Stones(
                listOf(
                    AppStone("a", "Instagram", "8 min", 0.75f), AppStone("b", "YouTube", "35 min", 0.3f),
                    AppStone("c", "Reddit", "Sealed", 1f, true), AppStone("d", "Games", "20 min"),
                    AppStone("e", "News", "10 min", 0.66f)
                ), "10 PM to 10 AM", null, true, today = "1 h 40 min"
            ), HomeActions()
        )
    }

    @Test fun homeEmergency() = shoot("05-home-emergency") {
        HomeScreen(
            Home.Stones(
                listOf(
                    AppStone("a", "Gallery", "Open now"), AppStone("b", "Maps", "Open now"),
                    AppStone("c", "Reddit", "Sealed", 1f, true)
                ), null, "Emergency apps are open until 4 PM", false
            ), HomeActions()
        )
    }

    @Test fun allSealed() = shoot("06-seal-all-running") {
        HomeScreen(
            Home.AllSealed(
                "10 PM", "3 h 25 min",
                listOf("Instagram", "YouTube", "Reddit", "Games", "News", "Chrome").map { it to it },
                true, true
            ), HomeActions()
        )
    }

    @Test fun setup() = shoot("02-setup") {
        HomeScreen(Home.Setup(listOf(true, false, false), false), HomeActions())
    }

    @Test fun yourWeek() = shoot("12-your-week") {
        val days = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
        val minutes = listOf(150L, 120L, 150L, 90L, 120L, 60L, 60L)
        WeekScreen(
            WeekState(days.zip(minutes).map { UsageHistory.Day(it.first, it.second) }, null, false, 41, 7, 1),
            {}, {}
        )
    }

    @Test fun session() = shoot("short-seal") { SessionScreen(null, 25, {}, {}, {}, {}, {}) }

    @Test fun settings() = shoot("settings") {
        SettingsScreen(
            SettingsState(
                "On. 10 PM to 10 AM", true, true,
                listOf(Permission("p", "See the open app (needed)", true)), false
            ), SettingsActions()
        )
    }

    @Test fun night() = shoot("11-night-seal") { NightScreen("12:15\u00a0AM", "8 h 40 min to go", {}, {}, {}) }

    @Test fun emergencyWait() = shoot("09-emergency-wait") {
        EmergencyScreen(
            EmergencyPlan(listOf("Gallery", "Gmail", "Maps"), listOf("Instagram", "YouTube", "Reddit"), 2),
            42, {}, {}, {}
        )
    }

    @Test fun pause() = shoot("07-pause-first") {
        PauseScreen("Instagram", "You opened it 6 times today. 8 minutes left.", 7, {}, {})
    }

    @Test fun sealed() = shoot("08-app-sealed") {
        BlockScreen(
            Blocked(
                "Instagram has no power until midnight", "You used all 30 minutes today.",
                "No emergency access for this app"
            ), {}, {}
        )
    }
}
