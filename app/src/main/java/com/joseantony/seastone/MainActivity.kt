package com.joseantony.seastone

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.joseantony.seastone.data.AppDatabase
import com.joseantony.seastone.focus.Blocker
import com.joseantony.seastone.focus.DeviceSignals
import com.joseantony.seastone.focus.FocusController
import com.joseantony.seastone.focus.FocusState
import com.joseantony.seastone.focus.Limits
import com.joseantony.seastone.focus.counted
import com.joseantony.seastone.service.SeastoneAccessibilityService
import com.joseantony.seastone.ui.AccessibilityWatch
import com.joseantony.seastone.ui.AppSelectionActivity
import com.joseantony.seastone.ui.AppStone
import com.joseantony.seastone.ui.EmergencyOverrideActivity
import com.joseantony.seastone.ui.Home
import com.joseantony.seastone.ui.HomeActions
import com.joseantony.seastone.ui.HomeScreen
import com.joseantony.seastone.ui.LimitActivity
import com.joseantony.seastone.ui.LockSetup
import com.joseantony.seastone.ui.Permissions
import com.joseantony.seastone.ui.SessionActivity
import com.joseantony.seastone.ui.SettingsActivity
import com.joseantony.seastone.ui.StatsActivity
import com.joseantony.seastone.ui.Times

class MainActivity : AppCompatActivity() {

    private val TAG = "MainActivity"

    private lateinit var prefs: SharedPreferences
    private lateinit var database: AppDatabase
    private val uiHandler = Handler(Looper.getMainLooper())
    private val lockSetup = LockSetup(this)

    private var home by mutableStateOf<Home?>(null)

    companion object {
        const val PREFS_NAME = "SeastonePrefs"
        const val KEY_RESET_HOUR = "reset_hour"
        const val KEY_RESET_MINUTE = "reset_minute"
        // Written by version 1.1; read once to carry its state over.
        const val KEY_RESTRICTION_ACTIVE = "restriction_active"
        const val KEY_RESTRICTION_START_DAY = "restriction_start_day"
        const val KEY_EMERGENCY_OVERRIDE = "emergency_override"
        const val KEY_EMERGENCY_UNTIL = "emergency_until"
        private const val KEY_USAGE_OFFERED = "usage_access_offered"
        /** How often the time still to go is rewritten. */
        private const val TICK_MILLIS = 30_000L
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.d(TAG, "onCreate: Initializing Seastone")
        prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        database = AppDatabase.getInstance(this)

        val actions = HomeActions(
            openApp = {
                startActivity(Intent(this, LimitActivity::class.java).putExtra(LimitActivity.EXTRA_PACKAGE, it))
            },
            addApp = { open(AppSelectionActivity::class.java) },
            sealAll = ::askToSealAll,
            holdHint = {
                Toast.makeText(this, "Hold the green stone to seal every app", Toast.LENGTH_SHORT).show()
            },
            timer = { open(SessionActivity::class.java) },
            week = { open(StatsActivity::class.java) },
            settings = { open(SettingsActivity::class.java) },
            emergency = { open(EmergencyOverrideActivity::class.java) },
            doStep = { step ->
                when (step) {
                    1 -> Permissions.openAccessibility(this)
                    2 -> Permissions.requestAdmin(this)
                    else -> open(AppSelectionActivity::class.java)
                }
            },
            help = { Permissions.showPhoneSaysNo(this) }
        )
        setContent { home?.let { HomeScreen(it, actions) } }
        offerUsageAccessOnce()
    }

    private fun open(screen: Class<*>) = startActivity(Intent(this, screen))

    /** Usage access is only a backup, so ask once, explain, and accept "no". */
    private fun offerUsageAccessOnce() {
        if (AppMonitorService.hasUsageAccess(this) || prefs.getBoolean(KEY_USAGE_OFFERED, false)) return
        prefs.edit().putBoolean(KEY_USAGE_OFFERED, true).apply()
        AlertDialog.Builder(this)
            .setTitle("Usage access (you can say no)")
            .setMessage(
                "It shows how long you use each app, and helps Seastone keep watch if Android " +
                    "stops it. You can skip this and allow it later in Settings."
            )
            .setPositiveButton("Open Settings") { _, _ -> Permissions.openUsageAccess(this) }
            .setNegativeButton("Skip", null)
            .show()
    }

    private fun updateUI() {
        val state = FocusState.get(this)
        val limits = Limits.get(this)
        val apps = database.getBlockedApps() + limits.limitedApps()
        val names = apps.mapNotNull { packageName -> label(packageName)?.let { packageName to it } }
            .sortedBy { it.second.lowercase() }

        val done = listOf(
            SeastoneAccessibilityService.isEnabled(this),
            DeviceSignals.isAdmin(this),
            apps.isNotEmpty()
        )
        val emergency = state.canUseEmergency()
        val override = state.overrideEndsAt()
        val focus = state.focusEndsAt()
        val session = state.sessionEndsAt()
        val night = state.nightEndsAt()
        val end = listOfNotNull(focus, session, night).maxOrNull()

        home = when {
            done.contains(false) -> Home.Setup(done, emergency)
            override == null && end != null -> Home.AllSealed(
                Times.clock(this, end), Times.duration(end - state.now()),
                // Picked apps and apps with a limit: a seal closes both.
                names.map { it.second },
                timer = session != null, emergency = emergency
            )
            else -> Home.Stones(
                names.map { (packageName, name) ->
                    // Emergency access opens some apps; a seal still holds the others.
                    when {
                        override == null -> stone(limits, packageName, name)
                        Blocker.isOpenForEmergency(this, state, packageName) ->
                            AppStone(packageName, name, "Open now")
                        night != null || Blocker.mustBlock(this, state, packageName) ->
                            AppStone(packageName, name, "Sealed", 1f, true)
                        else -> stone(limits, packageName, name)
                    }
                },
                Times.clock(this, state.nextResetAt()),
                if (state.nightEnabled) {
                    "${Times.minuteOfDay(this, state.nightStartMinute)} to " +
                        Times.minuteOfDay(this, state.nightEndMinute)
                } else {
                    null
                },
                override?.let { "Emergency apps are open until ${Times.clock(this, it)}" },
                emergency
            )
        }

        // Redraw when the current lock or override runs out, and as its time passes.
        uiHandler.removeCallbacksAndMessages(null)
        val change = state.nextChangeAt()?.let { (it - state.now()).coerceAtLeast(0) + 500 }
        val tick = if (end != null) TICK_MILLIS else null
        listOfNotNull(change, tick).minOrNull()?.let { uiHandler.postDelayed({ refreshAll() }, it) }
    }

    private fun stone(limits: Limits, packageName: String, name: String): AppStone {
        val limit = limits.limitFor(packageName) ?: return AppStone(packageName, name, "No limit")
        if (limits.sealOf(packageName) != null) return AppStone(packageName, name, "Sealed", 1f, true)
        val usage = limits.usage(packageName)
        return when {
            limit.minutes != null -> AppStone(
                packageName, name, "${limits.minutesLeft(packageName)} min",
                usage.usedMillis / (limit.minutes * 60_000f)
            )
            limit.opens != null -> AppStone(
                packageName, name, counted((limit.opens - usage.opens).coerceAtLeast(0), "open"),
                usage.opens / limit.opens.toFloat()
            )
            else -> AppStone(packageName, name, "Pause first")
        }
    }

    private fun label(packageName: String): String? = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(packageName, 0)).toString()
    } catch (e: PackageManager.NameNotFoundException) {
        null // On the list but no longer installed.
    }

    private fun refreshAll() {
        FocusController.refresh(this)
        updateUI()
    }

    private fun askToSealAll() {
        if (!DeviceSignals.isAdmin(this) || !SeastoneAccessibilityService.isEnabled(this)) {
            updateUI()
            return
        }
        val end = Times.clock(this, FocusState.get(this).nextResetAt())
        AlertDialog.Builder(this)
            .setTitle("Seal every app until $end?")
            .setMessage("The apps you picked close right away. There is no stop button.")
            .setPositiveButton("Seal all") { _, _ -> lockSetup.beforeLock { startFocusMode() } }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun startFocusMode() {
        Log.d(TAG, "Starting focus mode")
        val state = FocusState.get(this)
        state.startFocus()
        FocusController.refresh(this, state)
        updateUI()
    }

    private val accessibilityWatch = AccessibilityWatch(this) { refreshAll() }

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
        refreshAll()
    }

    override fun onPause() {
        super.onPause()
        uiHandler.removeCallbacksAndMessages(null)
    }
}
