package com.joseantony.seastone

import android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME
import android.content.Intent
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.assertIsOn
import android.widget.FrameLayout
import android.widget.TextView
import com.joseantony.seastone.data.AppDatabase
import com.joseantony.seastone.focus.FocusState
import com.joseantony.seastone.focus.ScreenInfo
import com.joseantony.seastone.service.SeastoneAccessibilityService
import com.joseantony.seastone.ui.AppSelectionActivity
import com.joseantony.seastone.widget.SeastoneWidget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The ways round a lock that are meant to be closed. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EscapesTest {
    @get:org.junit.Rule val compose = androidx.compose.ui.test.junit4.createEmptyComposeRule()

    private lateinit var database: AppDatabase
    private val state get() = FocusState.get(app)

    @Before fun setUp() {
        database = freshDatabase()
        database.addBlockedApp("com.bad")
        state.setProtection(false)
    }

    private fun tapWidget() =
        SeastoneWidget().onReceive(app, Intent(app, SeastoneWidget::class.java).setAction(SeastoneWidget.ACTION_START_FOCUS))

    @Test fun widgetStartsFocusButNeverStopsIt() {
        grantRequiredPermissions()
        tapWidget()
        val end = state.focusEndsAt()
        assertTrue(end != null)
        tapWidget()
        assertEquals(end, state.focusEndsAt())
        // The action the old widget used to stop with does nothing.
        SeastoneWidget().onReceive(app, Intent(app, SeastoneWidget::class.java).setAction("com.joseantony.seastone.TOGGLE_FOCUS"))
        assertEquals(end, state.focusEndsAt())
    }

    @Test fun widgetWillNotStartWithoutPermissions() {
        tapWidget()
        assertNull(state.focusEndsAt())
    }

    @Test fun widgetShowsTheLocksThatAreOn() {
        state.startSession(25)
        state.setNightSchedule(minuteFromNow(-60), minuteFromNow(60))
        state.setNightEnabled(true)
        state.startOverride()
        val id = shadowOf(android.appwidget.AppWidgetManager.getInstance(app))
            .createWidget(SeastoneWidget::class.java, R.layout.widget_focus)
        SeastoneWidget.refresh(app)
        val view = shadowOf(android.appwidget.AppWidgetManager.getInstance(app)).getViewFor(id)
        val text = view.findViewById<TextView>(R.id.widgetStatus).text.toString()
        assertTrue(text, "Timer until" in text && "Night seal until" in text && "Emergency apps open until" in text)
        assertEquals("Open Seastone", view.findViewById<TextView>(R.id.widgetButton).text.toString())
    }

    private fun assertAppsOnlyGrow() {
        database.removeBlockedApp("com.bad")
        database.setBlockedApps(emptySet())
        assertTrue("com.bad" in database.getBlockedApps())
        database.addBlockedApp("com.worse")
        assertTrue("com.worse" in database.getBlockedApps())
    }

    @Test fun appsCannotBeRemovedDuringFocusOrItsEmergencyPause() {
        state.startFocus()
        assertAppsOnlyGrow()
        state.startOverride()
        assertAppsOnlyGrow()
    }

    @Test fun appsCannotBeRemovedDuringASessionOrNightLock() {
        state.startSession(10)
        assertAppsOnlyGrow()
        state.stopSession()
        state.setNightSchedule(minuteFromNow(-60), minuteFromNow(60))
        state.setNightEnabled(true)
        assertAppsOnlyGrow()
    }

    @Test fun aStaleAppListScreenCannotUnblockEither() {
        val pm = shadowOf(app.packageManager)
        val activity = android.content.ComponentName("com.bad", "com.bad.Main")
        pm.addActivityIfNotPresent(activity)
        pm.addIntentFilterForActivity(activity, android.content.IntentFilter(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            addCategory(Intent.CATEGORY_DEFAULT)
        })
        Robolectric.buildActivity(AppSelectionActivity::class.java).setup()
        compose.waitUntil(5_000) {
            idle(50)
            compose.onAllNodesWithTag("app:com.bad").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("app:com.bad").assertIsOn()
        state.startFocus() // after the screen was opened
        compose.tap("app:com.bad")
        assertTrue("com.bad" in database.getBlockedApps())
        compose.onNodeWithTag("app:com.bad").assertIsOn()
    }

    @Test fun appsCanBeRemovedOnceNothingIsLocked() {
        state.startSession(10)
        advance(11)
        database.removeBlockedApp("com.bad")
        assertFalse("com.bad" in database.getBlockedApps())
    }

    private fun serviceShowing(vararg texts: String): SeastoneAccessibilityService {
        val service = Robolectric.buildService(SeastoneAccessibilityService::class.java).create().get()
            .also { it.queryExecutor = java.util.concurrent.Executor { task -> task.run() } }
        service.readScreen = { name, _ -> ScreenInfo(name, "com.android.settings.SubSettings", texts.toList()) }
        return service
    }

    private val ourPage get() = app.getString(R.string.accessibility_service_description)

    @Test fun protectionSendsHomeFromOurOwnPagesEvenDuringAnOverride() {
        state.setProtection(true)
        state.startFocus()
        state.startOverride()
        val service = serviceShowing("Seastone", ourPage)
        service.open("com.android.settings", "com.android.settings.SubSettings")
        assertEquals(listOf(GLOBAL_ACTION_HOME), shadowOf(service).globalActionsPerformed)
    }

    @Test fun otherSettingsPagesStayUsable() {
        state.setProtection(true)
        state.startFocus()
        val service = serviceShowing("Accessibility", "TalkBack", "Seastone")
        service.open("com.android.settings")
        assertTrue(shadowOf(service).globalActionsPerformed.isEmpty())
    }

    @Test fun protectionIsOnlyForLocksAndOnlyIfChosen() {
        val service = serviceShowing("Seastone", ourPage)
        state.setProtection(true)
        service.open("com.android.settings")
        state.setProtection(false)
        state.startFocus()
        service.open("com.android.settings")
        assertTrue(shadowOf(service).globalActionsPerformed.isEmpty())
    }

    @Test fun protectionCannotBeTurnedOffDuringALock() {
        state.setProtection(true)
        state.startSession(10)
        assertFalse(state.setProtection(false))
        assertTrue(state.protectionEnabled)
        advance(11)
        assertTrue(state.setProtection(false))
    }
}
