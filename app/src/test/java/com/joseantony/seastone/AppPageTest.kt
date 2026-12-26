package com.joseantony.seastone

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.joseantony.seastone.focus.Choice
import com.joseantony.seastone.focus.FocusState
import com.joseantony.seastone.focus.Limit
import com.joseantony.seastone.focus.Limits
import com.joseantony.seastone.focus.Seals
import com.joseantony.seastone.focus.Shut
import com.joseantony.seastone.ui.AppActivity
import com.joseantony.seastone.ui.AppSelectionActivity
import com.joseantony.seastone.ui.EmergencyAppsActivity
import com.joseantony.seastone.ui.LimitActivity
import com.joseantony.seastone.ui.SealText
import com.joseantony.seastone.ui.SetTimesActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SATURDAY
import java.time.DayOfWeek.SUNDAY
import java.time.DayOfWeek.THURSDAY
import java.time.DayOfWeek.TUESDAY
import java.time.DayOfWeek.WEDNESDAY

/** One app's page, set times and first setup, through the real screens. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppPageTest {
    @get:org.junit.Rule val compose = createEmptyComposeRule()

    private val seals get() = Seals.get(app)

    @Before fun setUp() {
        freshDatabase()
        FocusState.get(app).setProtection(false)
        grantRequiredPermissions()
        install("com.video", "Videos")
    }

    private fun page() = Robolectric.buildActivity(AppActivity::class.java, AppActivity.intent(app, "com.video")).setup()

    private fun started() = shadowOf(app).nextStartedActivity?.component?.className

    @Test fun sealingCanBeUndoneThenOnlyAskedForAtMidnight() {
        val screen = page()
        compose.tap("choice:SEALED")
        compose.onNodeWithTag("choice:SEALED").assertIsSelected()
        assertEquals(Shut.Why.SEALED, seals.shut("com.video")!!.why)
        compose.tap("btnUndo")
        assertNull(seals.shut("com.video"))

        compose.tap("choice:SEALED")
        advance(2)
        screen.pause().resume()
        compose.tap("btnUnseal")
        compose.onNodeWithTag("tvAfterMidnight").assertTextEquals("After midnight, it is open.")
        assertEquals(Shut.Why.OPENING, seals.shut("com.video")!!.why)
        compose.tap("btnKeepSealed")
        assertEquals(Shut.Why.SEALED, seals.shut("com.video")!!.why)
    }

    @Test fun dailyLimitAndSetTimesChangeNothingUntilSaved() {
        page()
        compose.tap("choice:LIMIT")
        assertEquals(LimitActivity::class.java.name, started())
        compose.tap("choice:SET_TIMES")
        assertEquals(SetTimesActivity::class.java.name, started())
        assertEquals(Choice.OPEN, seals.choice("com.video"))
    }

    @Test fun savingSetTimesSealsAtThoseTimes() {
        Robolectric.buildActivity(
            SetTimesActivity::class.java, Intent().putExtra(AppActivity.EXTRA_PACKAGE, "com.video")
        ).setup()
        compose.tap("day:SATURDAY")
        compose.tap("btnTimesSave")
        val times = seals.plan("com.video").times!!
        assertEquals(9 * 60 to 18 * 60, times.from to times.to)
        assertEquals(setOf(MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY, SATURDAY), times.days)
    }

    @Test fun setTimesNeedADay() {
        Robolectric.buildActivity(
            SetTimesActivity::class.java, Intent().putExtra(AppActivity.EXTRA_PACKAGE, "com.video")
        ).setup()
        listOf("MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY").forEach { compose.tap("day:$it") }
        compose.onNodeWithTag("tvTimesPromise").assertTextEquals("Pick at least one day.")
        compose.onNodeWithTag("btnTimesSave").assertIsNotEnabled()
    }

    @Test fun daysAreSaidInPlainWords() {
        assertEquals("every day", SealText.days(java.time.DayOfWeek.values().toSet()))
        assertEquals("Monday to Friday", SealText.days(setOf(MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY)))
        assertEquals("Friday to Monday", SealText.days(setOf(FRIDAY, SATURDAY, SUNDAY, MONDAY)))
        assertEquals("Monday, Wednesday", SealText.days(setOf(WEDNESDAY, MONDAY)))
        assertEquals("Saturday, Sunday", SealText.days(setOf(SATURDAY, SUNDAY)))
        val overnight = SealText.promise(app, 22 * 60, 7 * 60, setOf(MONDAY))
        assertTrue(overnight, " the next day, Monday. " in overnight)
    }

    @Test fun aSealedAppCannotBeUnpicked() {
        val database = com.joseantony.seastone.data.AppDatabase.getInstance(app)
        database.addBlockedApp("com.video")
        seals.seal("com.video")
        database.removeBlockedApp("com.video")
        assertTrue("com.video" in database.getBlockedApps())
    }

    @Test fun firstSetupGoesFromAppToAppThenToTheEmergencyApps() {
        val intent = AppActivity.intent(app, "com.video")
            .putStringArrayListExtra(AppActivity.EXTRA_QUEUE, arrayListOf())
        Robolectric.buildActivity(AppActivity::class.java, intent).setup()
        compose.tap("choice:SEALED")
        assertTrue("setup is not over yet", !Limits.get(app).setupFinished)
        compose.tap("btnNextApp")
        assertEquals(EmergencyAppsActivity::class.java.name, started())
    }
}
