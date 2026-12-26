package com.joseantony.seastone.ui

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.joseantony.seastone.data.AppDatabase
import com.joseantony.seastone.data.models.InstalledApp
import com.joseantony.seastone.focus.Blocker
import com.joseantony.seastone.focus.Limit
import com.joseantony.seastone.focus.FocusController
import com.joseantony.seastone.focus.Limits
import com.joseantony.seastone.focus.Seals
import com.joseantony.seastone.focus.UsageHistory
import com.joseantony.seastone.ui.theme.BackLink
import com.joseantony.seastone.ui.theme.BigButton
import com.joseantony.seastone.ui.theme.CheckRow
import com.joseantony.seastone.ui.theme.Headline
import com.joseantony.seastone.ui.theme.Label
import com.joseantony.seastone.ui.theme.Screen
import com.joseantony.seastone.ui.theme.Sea
import com.joseantony.seastone.ui.theme.body

data class PickRow(val packageName: String, val name: String, val note: String?, val ticked: Boolean)

/** "Which apps eat your time?": the apps Seastone looks after. */
class AppSelectionActivity : AppCompatActivity() {

    private val TAG = "AppSelectionActivity"
    private lateinit var database: AppDatabase

    private var allApps = listOf<InstalledApp>()
    /** Average minutes a day, when Usage access is allowed. */
    private var averages: Map<String, Long>? = null
    private val handler = Handler(Looper.getMainLooper())

    private var rows by mutableStateOf(listOf<PickRow>())
    private var status by mutableStateOf<String?>("Looking for your apps\u2026")
    private var withoutLimit by mutableStateOf(0)
    private var sorted by mutableStateOf("")
    private var query by mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        database = AppDatabase.getInstance(this)
        setContent {
            PickScreen(
                rows.filter { query.isBlank() || it.name.contains(query.trim(), ignoreCase = true) },
                sorted, status, query, withoutLimit,
                onQuery = { query = it },
                onToggle = ::toggle,
                onDone = ::done,
                onBack = ::finish
            )
        }
        loadApps()
    }

    override fun onResume() {
        super.onResume()
        // A limit may have changed on the screen we come back from.
        if (allApps.isNotEmpty()) render()
    }

    private fun loadApps() {
        // Load apps on a background thread
        Thread {
            try {
                val usage = UsageHistory.averages(this)
                val apps = getInstalledApps()
                    .sortedWith(compareBy({ -(usage?.get(it.packageName) ?: 0L) }, { it.appName.lowercase() }))
                handler.post {
                    averages = usage
                    allApps = apps
                    sorted = if (usage != null) "Most used first." else
                        "A to Z. Allow Usage access in Settings to see the most used first."
                    status = if (apps.isEmpty()) "No apps found." else null
                    render()
                }
            } catch (e: RuntimeException) {
                Log.e(TAG, "Error loading apps", e)
                handler.post { status = "The list of apps could not be read." }
            }
        }.start()
    }

    /** Every app with an icon, and anything already blocked, that can be blocked. */
    private fun getInstalledApps(): List<InstalledApp> {
        val pm = packageManager
        val launchable = pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0
        ).map { it.activityInfo.packageName }

        val blockedApps = database.getBlockedApps()
        val allowedApps = database.getAllowedApps()
        val neverBlocked = Blocker.neverBlocked(this)

        return (launchable + blockedApps).distinct()
            .filter { it !in neverBlocked }
            .mapNotNull { name ->
                try {
                    val appInfo = pm.getApplicationInfo(name, 0)
                    InstalledApp(
                        packageName = name,
                        appName = pm.getApplicationLabel(appInfo).toString(),
                        icon = null,
                        isSystemApp = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                        isBlocked = name in blockedApps,
                        isAllowed = name in allowedApps
                    )
                } catch (e: PackageManager.NameNotFoundException) {
                    null // On the list but no longer installed.
                }
            }
            .sortedBy { it.appName.lowercase() }
    }

    private fun render() {
        val limits = Limits.get(this)
        val seals = Seals.get(this)
        val blocked = database.getBlockedApps()
        rows = allApps.map { app ->
            val limit = limits.limitFor(app.packageName)
            val pending = limits.pendingFor(app.packageName)
            val plan = seals.plan(app.packageName)
            val note = when {
                plan.sealedForGood -> "Sealed"
                plan.sealed -> "Opens at midnight"
                plan.times != null -> "Sealed ${SealText.window(this, plan.times)}"
                pending != null && pending.limit.isNone -> "Limit ends tomorrow"
                limit != null -> LimitText.of(limit)
                else -> averages?.let { dailyUse(it[app.packageName] ?: 0L) }
            }
            PickRow(app.packageName, app.appName, note, app.packageName in blocked)
        }
        withoutLimit = queue().size
    }

    /** Picked apps that have no rule yet. */
    private fun queue(): List<String> {
        val limits = Limits.get(this)
        val blocked = database.getBlockedApps()
        return allApps.map { it.packageName }.filter {
            it in blocked && limits.limitFor(it) == null && Seals.get(this).plan(it).isEmpty &&
                Blocker.canLimit(this, it)
        }
    }

    private fun toggle(packageName: String, picked: Boolean) {
        val limits = Limits.get(this)
        if (picked) {
            database.addBlockedApp(packageName)
            // Picking it again withdraws a removal that was waiting.
            if (limits.pendingFor(packageName)?.limit?.isNone == true) limits.cancelPending(packageName)
        } else if (Seals.get(this).plan(packageName).sealed) {
            Toast.makeText(this, SEALED_MESSAGE, Toast.LENGTH_LONG).show()
        } else {
            database.removeBlockedApp(packageName)
            // The data layer has the last word: during a lock nothing is removed.
            if (packageName in database.getBlockedApps()) {
                Toast.makeText(this, LOCKED_MESSAGE, Toast.LENGTH_LONG).show()
            } else if (limits.limitFor(packageName) != null || !Seals.get(this).plan(packageName).isEmpty) {
                // Looser, so it waits for midnight like every other easing.
                FocusController.change(this) { it.open(packageName) }
            }
        }
        render()
    }

    private fun done() {
        val queue = queue()
        if (queue.isNotEmpty() || database.getBlockedApps().isNotEmpty()) AppActivity.next(this, queue)
        finish()
    }

    private companion object {
        const val SEALED_MESSAGE = "A sealed app cannot be removed. Unseal it first."
        const val LOCKED_MESSAGE = "Apps can't be removed while something is sealed"
    }
}

/** How long an app is used, from the whole minutes a day. */
internal fun dailyUse(minutes: Long): String {
    val time = Times.duration(minutes * 60_000)
    return if (minutes < 1) "${time.replaceFirstChar { it.uppercase() }} a day" else "About $time a day"
}

@Composable
fun PickScreen(
    rows: List<PickRow>,
    sorted: String,
    status: String?,
    query: String,
    withoutLimit: Int,
    onQuery: (String) -> Unit,
    onToggle: (String, Boolean) -> Unit,
    onDone: () -> Unit,
    onBack: () -> Unit
) = Screen(scroll = false) {
    BackLink("Back", onBack)
    Headline("Which apps eat your time?", 48, modifier = Modifier.padding(top = 4.dp))
    Label(status ?: sorted, body(17), Modifier.padding(top = 8.dp, bottom = 8.dp))
    BasicTextField(
        query, onQuery,
        Modifier.fillMaxWidth().semantics { contentDescription = "Find an app" }.testTag("etSearch"),
        textStyle = body(17), singleLine = true,
        decorationBox = { field ->
            Box(
                Modifier.fillMaxWidth().background(Sea.Light).heightIn(min = 48.dp).padding(horizontal = 18.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (query.isEmpty()) Label("Find an app", body(17, Sea.DarkStone))
                field()
            }
        }
    )
    Spacer(Modifier.height(12.dp))
    LazyColumn(Modifier.weight(1f)) {
        if (rows.isEmpty() && query.isNotBlank() && status == null) {
            item { Label("No app with that name.", body(17)) }
        }
        items(rows, key = { it.packageName }) { row ->
            CheckRow(
                row.name, row.note, row.ticked, { onToggle(row.packageName, it) },
                Modifier.testTag("app:${row.packageName}")
            )
            Spacer(Modifier.height(6.dp))
        }
    }
    Spacer(Modifier.height(12.dp))
    BigButton(
        when (withoutLimit) {
            0 -> "Done"
            1 -> "Set up 1 app"
            else -> "Set up $withoutLimit apps"
        },
        Sea.Dark, Sea.Lime, onDone, Modifier.testTag("btnPickDone")
    )
}
