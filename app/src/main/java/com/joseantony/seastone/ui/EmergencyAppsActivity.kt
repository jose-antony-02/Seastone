package com.joseantony.seastone.ui

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.joseantony.seastone.data.AppDatabase
import com.joseantony.seastone.focus.Blocker
import com.joseantony.seastone.focus.Limits
import com.joseantony.seastone.ui.theme.BackLink
import com.joseantony.seastone.ui.theme.BigButton
import com.joseantony.seastone.ui.theme.CheckRow
import com.joseantony.seastone.ui.theme.Headline
import com.joseantony.seastone.ui.theme.Label
import com.joseantony.seastone.ui.theme.Screen
import com.joseantony.seastone.ui.theme.Sea
import com.joseantony.seastone.ui.theme.body

data class EmergencyRow(val packageName: String, val name: String, val note: String, val chosen: Boolean)

/** The only apps that emergency access opens. */
class EmergencyAppsActivity : AppCompatActivity() {

    private val limits get() = Limits.get(this)

    /** Package and name, in the order first shown, so that rows do not jump. */
    private var apps = listOf<Pair<String, String>>()
    private var short = setOf<String>()
    private var showAll = false
    private var rows by mutableStateOf(listOf<EmergencyRow>())
    private var setup by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        apps = installed()
        val chosen = limits.emergencyApps() + limits.pendingEmergencyApps()
        // The chosen ones, and the apps that are sealed now, without the long list.
        short = chosen + AppDatabase.getInstance(this).getBlockedApps() + limits.limitedApps()
        showAll = apps.none { it.first in short }
        render()
        setContent {
            EmergencyAppsScreen(rows, setup, showAll, ::choose, {
                showAll = true
                render()
            }, {
                limits.finishSetup()
                finish()
            }, ::finish)
        }
    }

    private fun choose(packageName: String, chosen: Boolean) {
        if (chosen) limits.addEmergencyApp(packageName) else limits.removeEmergencyApp(packageName)
        short = short + packageName
        render()
    }

    private fun render() {
        setup = !limits.setupFinished
        val now = limits.emergencyApps()
        val later = limits.pendingEmergencyApps()
        rows = apps.filter { showAll || it.first in short }.map { (packageName, name) ->
            val note = when (packageName) {
                in now -> "Opens in an emergency"
                in later -> "Added. Starts tomorrow"
                else -> "Stays sealed"
            }
            EmergencyRow(packageName, name, note, packageName in now || packageName in later)
        }
    }

    /** Apps with an icon that are not always open anyway, chosen ones first. */
    private fun installed(): List<Pair<String, String>> {
        val pm = packageManager
        val chosen = limits.emergencyApps() + limits.pendingEmergencyApps()
        val always = Blocker.neverBlocked(this)
        val launchable = pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0
        ).map { it.activityInfo.packageName }
        return (launchable + chosen).distinct()
            .filter { it !in always }
            .mapNotNull { name ->
                try {
                    name to pm.getApplicationLabel(pm.getApplicationInfo(name, 0)).toString()
                } catch (e: PackageManager.NameNotFoundException) {
                    null
                }
            }
            .sortedWith(compareBy({ it.first !in chosen }, { it.second.lowercase() }))
    }
}

@Composable
fun EmergencyAppsScreen(
    rows: List<EmergencyRow>,
    setup: Boolean,
    showingAll: Boolean,
    onChoose: (String, Boolean) -> Unit,
    onAdd: () -> Unit,
    onDone: () -> Unit,
    onBack: () -> Unit
) = Screen {
    BackLink(if (setup) "Back" else "Settings", onBack)
    Headline("Emergency apps", 52, modifier = Modifier.padding(top = 8.dp))
    Label(
        "Only these open after the 60 second wait. Everything else stays sealed. Calls always work.",
        body(17), Modifier.padding(top = 8.dp, bottom = 24.dp)
    )
    rows.forEach { row ->
        CheckRow(
            row.name, row.note, row.chosen, { onChoose(row.packageName, it) },
            Modifier.testTag("app:${row.packageName}")
        )
        Spacer(Modifier.height(6.dp))
    }
    Label(
        if (setup) {
            "Choose them now. After you tap Done, a new one starts the next day."
        } else {
            "You can remove an app any time. A new one starts tomorrow, so you cannot add it in a weak moment."
        },
        body(16), Modifier.padding(top = 16.dp)
    )
    Spacer(Modifier.weight(1f))
    Spacer(Modifier.height(24.dp))
    if (!showingAll) {
        BigButton(
            "Add an app", if (setup) Sea.Stone else Sea.Dark, if (setup) Sea.Dark else Sea.Lime, onAdd,
            Modifier.testTag("btnAddEmergencyApp"), outline = Sea.Dark
        )
        Spacer(Modifier.height(12.dp))
    }
    if (setup) {
        BigButton("Done", Sea.Dark, Sea.Lime, onDone, Modifier.testTag("btnEmergencyAppsDone"))
    }
}
