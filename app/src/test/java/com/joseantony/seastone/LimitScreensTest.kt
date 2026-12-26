package com.joseantony.seastone

import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.app.usage.UsageEvents
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import com.joseantony.seastone.focus.FocusState
import com.joseantony.seastone.focus.Limit
import com.joseantony.seastone.focus.Limits
import com.joseantony.seastone.focus.UsageHistory
import com.joseantony.seastone.ui.LimitActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LimitScreensTest {
    private val limits get() = Limits.get(app)

    @Before fun setUp() {
        freshDatabase()
        FocusState.get(app).setProtection(false)
    }

    private fun limitScreen(name: String) = Robolectric.buildActivity(
        LimitActivity::class.java,
        Intent().setComponent(ComponentName(app, LimitActivity::class.java))
            .putExtra(LimitActivity.EXTRA_PACKAGE, name)
    ).setup().get()

    private fun LimitActivity.save(minutes: String) {
        findViewById<EditText>(R.id.etLimitMinutes).setText(minutes)
        findViewById<Button>(R.id.btnLimitSave).performClick()
    }

    @Test fun aLooserChangeShowsAsStartingTomorrowAndCanBeCancelled() {
        val screen = limitScreen("com.video")
        screen.save("30")
        assertEquals(Limit(minutes = 30), limits.limitFor("com.video"))
        screen.save("90")
        val pending = screen.findViewById<TextView>(R.id.tvLimitPending)
        assertEquals(View.VISIBLE, pending.visibility)
        assertEquals("Starts tomorrow: 90 minutes a day", pending.text.toString())
        screen.findViewById<Button>(R.id.btnLimitCancel).performClick()
        assertEquals(View.GONE, pending.visibility)
        assertEquals("30", screen.findViewById<EditText>(R.id.etLimitMinutes).text.toString())
        assertTrue("saving a limit does not end first setup", !limits.setupFinished)
    }

    @Test fun anAlwaysOpenAppCannotBeGivenALimit() {
        assertTrue(limitScreen("com.android.dialer").isFinishing)
        assertTrue(limitScreen("com.android.settings").isFinishing)
    }

    @Test fun theHelpForABlockedSwitchOpensAppInfo() {
        val main = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        grantRequiredPermissions()
        shadowOf(app.getSystemService(android.view.accessibility.AccessibilityManager::class.java))
            .setEnabledAccessibilityServiceList(emptyList())
        main.recreate()
        val screen = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val help = screen.findViewById<Button>(R.id.btnPhoneSaysNo)
        assertEquals(View.VISIBLE, help.visibility)
        help.performClick()
        val dialog = ShadowAlertDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idle(100)
        assertEquals(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            shadowOf(screen).nextStartedActivity.action
        )
    }

    @Test fun missedTimeComesFromTheUsageRecords() {
        val resumed = UsageEvents.Event.ACTIVITY_RESUMED
        val paused = UsageEvents.Event.ACTIVITY_PAUSED
        val off = UsageEvents.Event.SCREEN_NON_INTERACTIVE
        val events = listOf(
            Triple("a", paused, 1_500L), // was in front when the gap began
            Triple("a", resumed, 2_000L),
            Triple("android", off, 2_600L),
            Triple("b", resumed, 3_000L),
            Triple("a", resumed, 8_000L)
        )
        val time = UsageHistory.foregroundTime(events, setOf("a"), from = 1_000L, to = 9_000L)
        assertEquals(mapOf("a" to 500L + 600L + 1_000L), time)
    }
}
