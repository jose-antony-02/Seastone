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
import com.joseantony.seastone.focus.Seals
import com.joseantony.seastone.focus.Shut
import com.joseantony.seastone.focus.counted
import com.joseantony.seastone.service.SeastoneAccessibilityService
import com.joseantony.seastone.ui.AccessibilityWatch
import com.joseantony.seastone.ui.AppActivity
import com.joseantony.seastone.ui.AppSelectionActivity
import com.joseantony.seastone.ui.AppStone
import com.joseantony.seastone.ui.EmergencyOverrideActivity
import com.joseantony.seastone.ui.Home
import com.joseantony.seastone.ui.HomeActions
import com.joseantony.seastone.ui.HomeScreen
import com.joseantony.seastone.ui.LockSetup
import com.joseantony.seastone.ui.NightSealActivity
import com.joseantony.seastone.ui.Permissions
import com.joseantony.seastone.ui.SessionActivity
import com.joseantony.seastone.ui.SettingsActivity
import com.joseantony.seastone.ui.TimeActivity
import com.joseantony.seastone.ui.TimeReport
import com.joseantony.seastone.ui.SealText
import java.time.Instant
import java.time.ZoneId
import com.joseantony.seastone.focus.UsageHistory
import com.joseantony.seastone.ui.Times

class MainActivity : AppCompatActivity() {

    private val TAG = "MainActivity"

    private lateinit var prefs: SharedPreferences
    private lateinit var database: AppDatabase
    private val uiHandler = Handler(Looper.getMainLooper())
    private val lockSetup = LockSetup(this)

    private var home by mutableStateOf<Home?>(null)
    /** Today's minutes on the user's apps, once they have been read. */
    private var todayMinutes: Long? = null

    companion object {
        const val PREFS_NAME = "SeastonePrefs"
        /** Set by the widget: ask to seal everything. */
        const val EXTRA_SEAL_ALL = "seal_all"
        private const val DAY_MILLIS = 24 * 60 * 60_000L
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
                startActivity(AppActivity.intent(this, it))
            },
            addApp = { open(AppSelectionActivity::class.java) },
            sealAll = ::askToSealAll,
            undo = {
                FocusController.change(this) { it.undoAll() }
                updateUI()
            },
            holdHint = {
                Toast.makeText(this, "Hold the green stone to seal every app", Toast.LENGTH_SHORT).show()
            },
            timer = { open(SessionActivity::class.java) },
            time = { open(TimeActivity::class.java) },
            settings = { open(SettingsActivity::class.java) },
            night = { open(NightSealActivity::class.java) },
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
        val seals = Seals.get(this)
        val names = Blocker.yourApps(this)
            .mapNotNull { packageName -> label(packageName)?.let { packageName to it } }
            .sortedBy { it.second.lowercase() }

        val done = listOf(
            SeastoneAccessibilityService.isEnabled(this),
            DeviceSignals.isAdmin(this),
            names.isNotEmpty()
        )
        val emergency = state.canUseEmergency()
        val override = state.overrideEndsAt()
        val session = state.sessionEndsAt()
        val night = state.nightEndsAt()
        val undo = seals.undoAllSeconds()

        home = when {
            done.contains(false) -> Home.Setup(done, emergency)
            override == null && session != null -> Home.AllSealed(
                Times.clock(this, session), Times.duration(session - state.now()),
                names, timer = true, emergency = emergency
            )
            else -> Home.Stones(
                names.map { (packageName, name) -> stone(state, limits, seals, packageName, name) },
                if (state.nightEnabled) {
                    "${Times.minuteOfDay(this, state.nightStartMinute)} to " +
                        Times.minuteOfDay(this, state.nightEndMinute)
                } else {
                    null
                },
                override?.let { "Emergency apps are open until ${Times.clock(this, it)}" },
                emergency,
                canSealAll = Blocker.leftToSeal(this).isNotEmpty(),
                undoSeconds = undo,
                today = todayMinutes?.let(TimeReport::used),
                guess = todayMinutes?.let { TimeActivity.guessDue(this, it) } == true
            )
        }

        // Redraw when something starts or runs out, and as its time passes.
        uiHandler.removeCallbacksAndMessages(null)
        val change = state.nextChangeAt()?.let { (it - state.now()).coerceAtLeast(0) + 500 }
        val tick = when {
            undo > 0 -> 1000L
            session != null -> TICK_MILLIS
            else -> null
        }
        listOfNotNull(change, tick).minOrNull()?.let { uiHandler.postDelayed({ refreshAll() }, it) }
    }

    private fun readToday() {
        UsageHistory.background.execute {
            val read = try {
                UsageHistory.history(this)?.last()?.minutes(Blocker.yourApps(this))
            } catch (e: RuntimeException) {
                Log.w(TAG, "Could not read the usage records", e)
                null
            }
            runOnUiThread {
                if (read != todayMinutes && !isDestroyed) {
                    todayMinutes = read
                    updateUI()
                }
            }
        }
    }

    private fun stone(
        state: FocusState, limits: Limits, seals: Seals, packageName: String, name: String
    ): AppStone {
        fun sealed(note: String) = AppStone(packageName, name, note, 1f, true)
        val override = state.overrideEndsAt() != null
        // Emergency access opens some apps; a seal still holds the others.
        if (override && Blocker.isOpenForEmergency(this, state, packageName)) {
            return AppStone(packageName, name, "Open now")
        }
        val shut = seals.shut(packageName)
        return when {
            shut?.why == Shut.Why.SEALED -> sealed("Sealed")
            shut?.why == Shut.Why.OPENING -> sealed("Opens at midnight")
            shut != null -> sealed("Until ${Times.clock(this, shut.until!!)}")
            state.nightEndsAt() != null || state.sessionEndsAt() != null -> sealed("Sealed")
            else -> limitStone(limits, packageName, name) ?: openStone(state, seals, packageName, name)
        }
    }

    /** An app with no rule holding it now: it may still have set times to come. */
    private fun openStone(state: FocusState, seals: Seals, packageName: String, name: String): AppStone {
        val now = state.now()
        val zone = ZoneId.systemDefault()
        val next = seals.plan(packageName).nextChange(now, zone)
        val note = when {
            next == null -> "Open"
            next - now < DAY_MILLIS -> "Seals ${Times.clock(this, next)}"
            else -> "Seals ${SealText.dayName(Instant.ofEpochMilli(next).atZone(zone).dayOfWeek)}"
        }
        return AppStone(packageName, name, note)
    }

    /** Null for an app without a daily limit. */
    private fun limitStone(limits: Limits, packageName: String, name: String): AppStone? {
        val limit = limits.limitFor(packageName) ?: return null
        if (limits.sealOf(packageName) != null) return AppStone(packageName, name, "Sealed", 1f, true)
        val usage = limits.usage(packageName)
        return when {
            limit.minutes != null -> AppStone(
                packageName, name, "${limits.minutesLeft(packageName)} min left",
                usage.usedMillis / (limit.minutes * 60_000f)
            )
            limit.opens != null -> AppStone(
                packageName, name, "${counted((limit.opens - usage.opens).coerceAtLeast(0), "open")} left",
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
        if (Blocker.leftToSeal(this).isEmpty()) return
        AlertDialog.Builder(this)
            .setTitle("Seal every app?")
            .setMessage(
                "Each app stays shut until you unseal it, and unsealing starts at midnight. " +
                    "You can undo for one minute."
            )
            .setPositiveButton("Seal all") { _, _ -> lockSetup.beforeLock { sealAll() } }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun sealAll() {
        Log.d(TAG, "Sealing all")
        FocusController.change(this) {
            it.sealAll(Blocker.leftToSeal(this))
            Limits.get(this).finishSetup()
        }
        updateUI()
    }

    /** The widget asks through the intent; answered once. */
    private fun sealAllIfAsked() {
        if (!intent.getBooleanExtra(EXTRA_SEAL_ALL, false)) return
        intent.removeExtra(EXTRA_SEAL_ALL)
        val state = FocusState.get(this)
        if (state.nightEndsAt() == null && state.overrideEndsAt() == null) askToSealAll()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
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
        readToday()
        sealAllIfAsked()
    }

    override fun onPause() {
        super.onPause()
        uiHandler.removeCallbacksAndMessages(null)
    }
}
