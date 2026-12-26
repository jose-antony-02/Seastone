package com.joseantony.seastone

import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.onNodeWithTag
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.provider.Settings
import com.joseantony.seastone.data.AppDatabase
import com.joseantony.seastone.data.models.BlockedAttempt
import com.joseantony.seastone.focus.FocusController
import com.joseantony.seastone.focus.FocusState
import com.joseantony.seastone.service.ReminderReceiver
import com.joseantony.seastone.ui.SessionActivity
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
import org.xmlpull.v1.XmlPullParser
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CorrectnessTest {
    @get:org.junit.Rule val compose = androidx.compose.ui.test.junit4.createEmptyComposeRule()

    private lateinit var database: AppDatabase
    private val state get() = FocusState.get(app)

    @Before fun setUp() {
        database = freshDatabase()
        state.setProtection(false)
    }

    private fun todayKey(c: Calendar = Calendar.getInstance()) =
        "${c.get(Calendar.YEAR)}-${c.get(Calendar.MONTH) + 1}-${c.get(Calendar.DAY_OF_MONTH)}"

    @Test fun blockedTodayCountsEveryAttempt() {
        repeat(3) { database.recordBlockedAttempt("a", "A") }
        assertEquals(3, database.getDailyStats().blockedAttempts)
    }

    @Test fun attemptsSavedByTheOldVersionAreCounted() {
        val old = List(2) { BlockedAttempt(1L, "a", "A") }
        app.getSharedPreferences("SeastoneDatabase", Context.MODE_PRIVATE).edit()
            .putString("attempts_${todayKey()}", BlockedAttempt.toJsonList(old)).commit()
        assertEquals(2, database.getDailyStats().blockedAttempts)
        database.recordBlockedAttempt("a", "A")
        assertEquals(3, database.getDailyStats().blockedAttempts)
    }

    @Test fun focusTimeOverMidnightIsSplitBetweenTheDays() {
        val start = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 31, 23, 30, 20)
            set(Calendar.MILLISECOND, 0)
        }
        val end = (start.clone() as Calendar).apply { add(Calendar.MINUTE, 90) }
        database.begin(start.timeInMillis)
        database.end(end.timeInMillis)
        assertEquals(29, database.getDailyStats("2026-12-31").focusTimeMinutes)
        assertEquals(61, database.getDailyStats("2027-1-1").focusTimeMinutes)
        assertEquals(90L, database.getTotalFocusTimeMinutes())
    }

    private fun alarmTimes() = shadowOf(app.getSystemService(AlarmManager::class.java))
        .scheduledAlarms.map { it.triggerAtTime }

    private fun assertAlarmNear(expected: Long) =
        assertTrue("alarm at $expected in ${alarmTimes()}", alarmTimes().any { kotlin.math.abs(it - expected) < 2000 })

    private val tenMinutes = 10 * 60_000L

    @Test fun focusHasAnEndingSoonReminder() {
        state.startFocus()
        FocusController.refresh(app)
        assertAlarmNear(state.focusEndsAt()!! - tenMinutes)
    }

    @Test fun nightLockReminderFollowsEditsAndSurvivesReboot() {
        state.setNightSchedule(minuteFromNow(120), minuteFromNow(180))
        state.setNightEnabled(true)
        FocusController.refresh(app)
        val first = state.nextNightStart()!!
        assertAlarmNear(first - tenMinutes)

        state.setNightSchedule(minuteFromNow(240), minuteFromNow(300))
        FocusController.refresh(app)
        assertAlarmNear(state.nextNightStart()!! - tenMinutes)
        assertFalse(alarmTimes().any { kotlin.math.abs(it - (first - tenMinutes)) < 2000 })

        ResetReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertAlarmNear(state.nextNightStart()!! - tenMinutes)

        state.setNightEnabled(false)
        FocusController.refresh(app)
        assertTrue(alarmTimes().isEmpty())
    }

    private fun notifications() =
        shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.size

    private fun remind(type: String) =
        ReminderReceiver().onReceive(app, Intent().putExtra(ReminderReceiver.TYPE, type))

    @Test fun remindersAreShownOnlyWhenTheyAreTrue() {
        remind(ReminderReceiver.NIGHT_STARTING)
        assertEquals(0, notifications())
        state.setNightSchedule(minuteFromNow(10), minuteFromNow(60))
        state.setNightEnabled(true)
        remind(ReminderReceiver.NIGHT_STARTING)
        assertEquals(1, notifications())
    }

    private fun startSessionFromScreen(): SessionActivity {
        val screen = Robolectric.buildActivity(SessionActivity::class.java).setup().get()
        compose.tap("btnQuick25")
        return screen
    }

    @Test fun notificationPermissionIsAskedOnceWhenALockFirstStarts() {
        val first = startSessionFromScreen()
        val request = shadowOf(first).lastRequestedPermission
        assertEquals(android.Manifest.permission.POST_NOTIFICATIONS, request.requestedPermissions.single())
        assertTrue("the lock does not wait for the answer", state.sessionEndsAt() != null)
        state.stopSession()
        assertNull(shadowOf(startSessionFromScreen()).lastRequestedPermission)
    }

    @Test fun usageAccessIsNeverForcedOpen() {
        shadowOf(app.getSystemService(android.app.AppOpsManager::class.java)).setMode(
            android.app.AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(),
            app.packageName, android.app.AppOpsManager.MODE_IGNORED
        )
        repeat(2) {
            val screen = Robolectric.buildActivity(MainActivity::class.java).setup().get()
            val started = shadowOf(screen).nextStartedActivity
            assertFalse(started?.action == Settings.ACTION_USAGE_ACCESS_SETTINGS)
        }
    }

    @Test fun deviceAdminAsksOnlyToLockTheScreen() {
        val parser = app.resources.getXml(R.xml.device_admin)
        val tags = mutableListOf<String>()
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.START_TAG) tags.add(parser.name)
        }
        assertEquals(listOf("device-admin", "uses-policies", "force-lock"), tags)
    }

    @Test fun debugInfoIsHiddenInReleaseBuilds() {
        app.applicationInfo.flags = app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE.inv()
        Robolectric.buildActivity(com.joseantony.seastone.ui.SettingsActivity::class.java).setup().visible()
        compose.onNodeWithTag("btnEmergencyApps").assertExists()
        compose.onNodeWithTag("btnDebugInfo").assertDoesNotExist()
    }

    @Test fun theSettingsScreenShowsTheScheduleAndProtection() {
        state.setProtection(true)
        state.startSession(10)
        Robolectric.buildActivity(com.joseantony.seastone.ui.SettingsActivity::class.java).setup()
        compose.onNodeWithTag("switchProtection").assertIsOn().assertIsNotEnabled()
        compose.onNodeWithTag("tvResetTime").assertTextContains("10\u00a0PM", substring = true)
    }
}
