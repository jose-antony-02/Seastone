package com.joseantony.seastone

import android.app.AppOpsManager
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.util.Log
import com.joseantony.seastone.focus.Blocker
import com.joseantony.seastone.focus.FocusController
import com.joseantony.seastone.focus.FocusState
import com.joseantony.seastone.service.SeastoneAccessibilityService
import com.joseantony.seastone.service.NotificationHelper

/**
 * Keeps the process in the foreground while something is locked, and blocks from
 * usage events only when the accessibility service is not running.
 */
class AppMonitorService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var isRunning = false
    private var queriedUpTo = 0L
    private var frontPackage = ""
    private var frontSince = 0L
    private var handledSince = 0L

    private val tick = object : Runnable {
        override fun run() {
            val state = FocusState.get(this@AppMonitorService)
            if (!Blocker.anythingShut(this@AppMonitorService, state)) {
                FocusController.refresh(this@AppMonitorService, state)
                stopSelf()
                return
            }
            try {
                if (!SeastoneAccessibilityService.isConnected) checkCurrentApp(state)
            } catch (e: SecurityException) {
                Log.e(TAG, "Cannot read usage events", e)
            }
            // While the accessibility service is there, this one has nothing to watch.
            handler.postDelayed(
                this, if (SeastoneAccessibilityService.isConnected) IDLE_INTERVAL else CHECK_INTERVAL
            )
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Android kills the app if a started foreground service does not do this,
        // so it comes before any reason to stop.
        startForeground(
            NotificationHelper.NOTIFICATION_ID_SERVICE,
            NotificationHelper(this).createServiceNotification()
        )
        if (!hasUsageAccess(this)) {
            Log.w(TAG, "No usage access; relying on the accessibility service")
            stopSelf()
            return START_NOT_STICKY
        }
        running = this
        if (!isRunning) {
            isRunning = true
            handler.post(tick)
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        isRunning = false
        if (running === this) running = null
        handler.removeCallbacksAndMessages(null)
    }

    private fun tickNow() {
        if (!isRunning) return
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    private fun checkCurrentApp(state: FocusState) {
        val now = System.currentTimeMillis()
        val from = if (queriedUpTo == 0L) now - FIRST_LOOK_BACK else queriedUpTo - OVERLAP
        val events = (getSystemService(USAGE_STATS_SERVICE) as UsageStatsManager).queryEvents(from, now)
        queriedUpTo = now

        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED && event.timeStamp > frontSince) {
                frontPackage = event.packageName
                frontSince = event.timeStamp
            }
        }

        // Each resume is handled once. One seen while blocking is paused stays
        // unhandled, so it is blocked as soon as blocking resumes.
        if (frontSince > handledSince && Blocker.mustBlock(this, state, frontPackage)) {
            handledSince = frontSince
            Blocker.userIsElsewhere()
            Blocker.block(this, frontPackage) {
                startActivity(
                    Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_HOME)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }

    companion object {
        private const val TAG = "AppMonitorService"
        const val CHECK_INTERVAL = 500L
        const val IDLE_INTERVAL = 30_000L
        private var running: AppMonitorService? = null

        /** The accessibility service has gone: watch in its place at once. */
        fun takeOver() {
            running?.tickNow()
        }
        private const val FIRST_LOOK_BACK = 60 * 60_000L
        private const val OVERLAP = 2_000L

        fun hasUsageAccess(context: Context): Boolean {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            return appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName
            ) == AppOpsManager.MODE_ALLOWED
        }
    }
}
