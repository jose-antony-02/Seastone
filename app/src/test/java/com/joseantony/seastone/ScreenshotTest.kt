package com.joseantony.seastone

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import com.joseantony.seastone.ui.EmergencyPlan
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

    @Test fun night() = shoot("11-night-seal") { NightScreen("10 AM", "8 h 40 min to go", {}, {}, {}) }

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
