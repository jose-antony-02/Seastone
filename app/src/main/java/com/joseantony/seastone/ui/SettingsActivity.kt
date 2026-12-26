package com.joseantony.seastone.ui

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.joseantony.seastone.AppMonitorService
import com.joseantony.seastone.data.AppDatabase
import com.joseantony.seastone.focus.DeviceSignals
import com.joseantony.seastone.focus.FocusController
import com.joseantony.seastone.focus.FocusState
import com.joseantony.seastone.service.SeastoneAccessibilityService
import com.joseantony.seastone.ui.theme.BackLink
import com.joseantony.seastone.ui.theme.BigButton
import com.joseantony.seastone.ui.theme.Card
import com.joseantony.seastone.ui.theme.CheckRow
import com.joseantony.seastone.ui.theme.Headline
import com.joseantony.seastone.ui.theme.Label
import com.joseantony.seastone.ui.theme.Screen
import com.joseantony.seastone.ui.theme.Sea
import com.joseantony.seastone.ui.theme.body

data class Permission(val tag: String, val name: String, val allowed: Boolean)

data class SettingsState(
    val sealEnd: String,
    val canChangeSealEnd: Boolean,
    val night: String,
    val nightOn: Boolean,
    /** Night seal is running, so nothing about it can change. */
    val nightFixed: Boolean,
    val protect: Boolean,
    val canChangeProtect: Boolean,
    val permissions: List<Permission>,
    val debug: Boolean
)

class SettingsActions(
    val sealEnd: () -> Unit = {},
    val emergencyApps: () -> Unit = {},
    val nightToggle: () -> Unit = {},
    val nightTimes: () -> Unit = {},
    val nightTest: () -> Unit = {},
    val protect: (Boolean) -> Unit = {},
    val permission: (String) -> Unit = {},
    val help: () -> Unit = {},
    val debug: () -> Unit = {},
    val back: () -> Unit = {}
)

class SettingsActivity : AppCompatActivity() {

    private val lockSetup = LockSetup(this)
    private val controls = ScheduleControls(this, lockSetup) {
        FocusController.refresh(this)
        render()
    }

    private var shown by mutableStateOf<SettingsState?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val actions = SettingsActions(
            sealEnd = { controls.pickResetTime() },
            emergencyApps = { startActivity(Intent(this, EmergencyAppsActivity::class.java)) },
            nightToggle = { controls.toggleNightLock() },
            nightTimes = { controls.pickNightTimes() },
            nightTest = { controls.testNightLock() },
            protect = { checked ->
                if (!FocusState.get(this).setProtection(checked)) {
                    Toast.makeText(this, "Protection stays on while something is sealed", Toast.LENGTH_LONG).show()
                }
                render()
            },
            permission = { tag ->
                when (tag) {
                    "permAccessibility" -> Permissions.openAccessibility(this)
                    "permAdmin" -> Permissions.requestAdmin(this)
                    "permNotifications" -> Permissions.openNotificationSettings(this)
                    else -> Permissions.openUsageAccess(this)
                }
            },
            help = { Permissions.showPhoneSaysNo(this) },
            debug = ::showDebugInfo,
            back = ::finish
        )
        setContent { shown?.let { SettingsScreen(it, actions) } }
    }

    private val accessibilityWatch = AccessibilityWatch(this) { render() }

    override fun onStart() {
        super.onStart()
        accessibilityWatch.start()
    }

    override fun onStop() {
        accessibilityWatch.stop()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        val state = FocusState.get(this)
        shown = SettingsState(
            sealEnd = "Seal all ends at ${controls.minuteText(state.resetHour * 60 + state.resetMinute)}",
            canChangeSealEnd = state.focusEndsAt() == null,
            night = controls.nightStatus(),
            nightOn = state.nightEnabled,
            nightFixed = state.nightEndsAt() != null,
            protect = state.protectionEnabled,
            canChangeProtect = !state.isProtectingNow(),
            permissions = listOf(
                Permission("permAccessibility", "See the open app (needed)", SeastoneAccessibilityService.isEnabled(this)),
                Permission("permAdmin", "Lock the screen (needed)", DeviceSignals.isAdmin(this)),
                Permission("permNotifications", "Reminders", LockSetup.notificationsGranted(this)),
                Permission("permUsage", "Usage access (your week)", AppMonitorService.hasUsageAccess(this))
            ),
            // Debug information is for development builds only.
            debug = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        )
    }

    private fun showDebugInfo() {
        val database = AppDatabase.getInstance(this)
        val blockedApps = database.getBlockedApps()
        val allowedApps = database.getAllowedApps()

        val message = """
            Usage Stats: ${AppMonitorService.hasUsageAccess(this)}
            Admin Active: ${DeviceSignals.isAdmin(this)}
            Accessibility: ${SeastoneAccessibilityService.isEnabled(this)}
            Is Blocking: ${FocusState.get(this).isBlockingNow()}

            Blocked Apps (${blockedApps.size}):
            ${blockedApps.joinToString(", ").takeIf { it.isNotEmpty() } ?: "None"}

            Allowed Apps (${allowedApps.size}):
            ${allowedApps.take(10).joinToString(", ")}...
        """.trimIndent()

        AlertDialog.Builder(this)
            .setTitle("Debug Info")
            .setMessage(message)
            .setPositiveButton("OK", null)
            .show()

        Log.d("SettingsActivity", message)
    }
}

@Composable
fun SettingsScreen(state: SettingsState, actions: SettingsActions) = Screen {
    BackLink("Home", actions.back)
    Headline("Settings", 56, modifier = Modifier.padding(top = 8.dp))

    Section("Night seal")
    Label(state.night, body(17), Modifier.padding(bottom = 12.dp).testTag("tvSettingsNight"))
    Choice(
        if (state.nightOn) "Turn Night seal off" else "Turn Night seal on", actions.nightToggle,
        "btnNightToggle", !state.nightFixed
    )
    Choice("Change the times", actions.nightTimes, "btnNightTimes", !state.nightFixed)
    Choice("Try it for 5 minutes", actions.nightTest, "btnNightTest", !state.nightFixed)

    Section("Seal all")
    Label(state.sealEnd, body(17), Modifier.padding(bottom = 12.dp).testTag("tvResetTime"))
    Choice("Change the end time", actions.sealEnd, "btnResetTime", state.canChangeSealEnd)

    Section("Emergency")
    Choice("Emergency apps", actions.emergencyApps, "btnEmergencyApps")

    Section("Protect Seastone")
    CheckRow(
        "Protect while sealed", LockSetup.PROTECTION_EXPLANATION, state.protect, actions.protect,
        Modifier.testTag("switchProtection"), state.canChangeProtect, Role.Switch
    )

    Section("Permissions")
    state.permissions.forEach { permission ->
        Card(
            Modifier.clickable(onClickLabel = "Change", role = Role.Button) { actions.permission(permission.tag) }
                .testTag(permission.tag)
        ) {
            Column(Modifier.weight(1f)) {
                Label(permission.name, body(18, weight = FontWeight.Bold))
                Label(if (permission.allowed) "Allowed" else "Not allowed. Tap to change.", body(15))
            }
        }
        Spacer(Modifier.height(6.dp))
    }
    Spacer(Modifier.height(12.dp))
    Choice("My phone says no. Help me", actions.help, "btnPhoneSaysNo")
    if (state.debug) Choice("Debug info", actions.debug, "btnDebugInfo")
}

@Composable
private fun Section(title: String) = Label(
    title, body(20, weight = FontWeight.Bold),
    Modifier.padding(top = 28.dp, bottom = 8.dp).semantics { heading() }
)

@Composable
private fun Choice(text: String, onClick: () -> Unit, tag: String, enabled: Boolean = true) {
    BigButton(
        text, if (enabled) Sea.Light else Sea.Stone, if (enabled) Sea.Dark else Sea.Line,
        onClick, Modifier.testTag(tag), enabled, outline = if (enabled) null else Sea.Line
    )
    Spacer(Modifier.height(6.dp))
}
