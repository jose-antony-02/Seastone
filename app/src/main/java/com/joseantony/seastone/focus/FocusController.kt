package com.joseantony.seastone.focus

import android.content.Context
import android.content.Intent
import android.util.Log
import com.joseantony.seastone.AppMonitorService
import com.joseantony.seastone.data.AppDatabase
import com.joseantony.seastone.widget.SeastoneWidget

/** Brings alarms, the monitor service and the widget in line with [FocusState]. */
object FocusController {
    fun refresh(context: Context, state: FocusState = FocusState.get(context)) {
        state.reconcile()
        FocusAlarms.sync(context, state)
        // Kept for "Your week". A 5 minute test outside the schedule is not a night.
        val night = state.nightEndsAt()
        if (night != null && state.nightEnabled &&
            state.nightWouldBeActive(state.nightStartMinute, state.nightEndMinute)
        ) {
            AppDatabase.getInstance(context).recordNight(night)
        }
        val monitor = Intent(context, AppMonitorService::class.java)
        if (!Blocker.anythingShut(context, state)) {
            context.stopService(monitor)
        } else if (AppMonitorService.hasUsageAccess(context)) {
            // Without usage access the service can do nothing but flash a notification.
            try {
                context.startForegroundService(monitor)
            } catch (e: IllegalStateException) {
                // Background start refused. The accessibility service still blocks.
                Log.w("FocusController", "Monitor service not started", e)
            }
        }
        SeastoneWidget.refresh(context)
    }

    /** The one way the screens change a seal, so that alarms and widget follow. */
    fun change(context: Context, action: (Seals) -> Unit) {
        val state = FocusState.get(context)
        // Note how the clock stands before there is anything to win by moving it.
        state.noteClock()
        action(Seals.get(context))
        refresh(context, state)
    }
}
