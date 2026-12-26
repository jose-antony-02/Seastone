package com.joseantony.seastone.ui

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.MenuItem
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.joseantony.seastone.R
import com.joseantony.seastone.data.models.InstalledApp
import com.joseantony.seastone.focus.Blocker
import com.joseantony.seastone.focus.Limits

/** The only apps that emergency access opens. */
class EmergencyAppsActivity : AppCompatActivity() {

    private val limits get() = Limits.get(this)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentWithToolbar(R.layout.activity_emergency_apps)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = "Emergency apps"

        findViewById<TextView>(R.id.tvEmergencyAppsHelp).setText(
            if (limits.setupFinished) R.string.emergency_apps_later else R.string.emergency_apps_setup
        )
        findViewById<Button>(R.id.btnEmergencyAppsDone).setOnClickListener {
            limits.finishSetup()
            finish()
        }

        val list = findViewById<RecyclerView>(R.id.recyclerEmergencyApps)
        list.layoutManager = LinearLayoutManager(this)
        lateinit var adapter: AppListAdapter
        adapter = AppListAdapter(
            apps().toMutableList(),
            checkLabel = "Emergency",
            detail = { app ->
                if (app.packageName in limits.pendingEmergencyApps()) "Starts tomorrow" else app.packageName
            },
            onAppToggle = { app, chosen ->
                if (chosen) limits.addEmergencyApp(app.packageName)
                else limits.removeEmergencyApp(app.packageName)
                list.post { adapter.notifyDataSetChanged() }
            }
        )
        list.adapter = adapter
    }

    /** Apps with an icon that are not always open anyway, chosen ones first. */
    private fun apps(): List<InstalledApp> {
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
                    val info = pm.getApplicationInfo(name, 0)
                    InstalledApp(
                        packageName = name,
                        appName = pm.getApplicationLabel(info).toString(),
                        icon = pm.getApplicationIcon(info),
                        isSystemApp = info.flags and ApplicationInfo.FLAG_SYSTEM != 0,
                        isBlocked = name in chosen // the adapter's tick
                    )
                } catch (e: PackageManager.NameNotFoundException) {
                    null
                }
            }
            .sortedWith(compareBy({ !it.isBlocked }, { it.appName.lowercase() }))
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            finish()
            return true
        }
        return super.onOptionsItemSelected(item)
    }
}
