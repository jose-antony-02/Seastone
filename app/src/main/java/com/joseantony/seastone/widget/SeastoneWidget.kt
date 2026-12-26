package com.joseantony.seastone.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.joseantony.seastone.MainActivity
import com.joseantony.seastone.R
import com.joseantony.seastone.focus.DeviceSignals
import com.joseantony.seastone.focus.FocusController
import com.joseantony.seastone.focus.FocusState
import com.joseantony.seastone.service.SeastoneAccessibilityService
import com.joseantony.seastone.ui.Times

class SeastoneWidget : AppWidgetProvider() {

    companion object {
        const val ACTION_START_FOCUS = "com.joseantony.seastone.START_FOCUS"

        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, SeastoneWidget::class.java))
            if (ids.isNotEmpty()) SeastoneWidget().onUpdate(context, manager, ids)
        }
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            updateAppWidget(context, appWidgetManager, appWidgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)

        if (intent.action == ACTION_START_FOCUS) {
            val state = FocusState.get(context)
            // Checked again here: permissions may have gone since the widget was drawn.
            if (state.focusEndsAt() == null && canStart(context, state)) {
                state.startFocus()
            }
            FocusController.refresh(context, state)
        }
    }

    private fun canStart(context: Context, state: FocusState): Boolean =
        state.protectionAsked &&
            DeviceSignals.isAdmin(context) &&
            SeastoneAccessibilityService.isEnabled(context)

    private fun updateAppWidget(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int
    ) {
        val state = FocusState.get(context)
        val focusEnd = state.focusEndsAt()
        val lines = listOfNotNull(
            focusEnd?.let { "Sealed until ${Times.clock(context, it)}" },
            state.sessionEndsAt()?.let { "Timer until ${Times.clock(context, it)}" },
            state.nightEndsAt()?.let { "Night seal until ${Times.clock(context, it)}" },
            state.overrideEndsAt()?.takeIf { state.isAnyLockActive() }
                ?.let { "Emergency apps open until ${Times.clock(context, it)}" }
        )
        val startHere = focusEnd == null && state.nightEndsAt() == null && canStart(context, state)

        val views = RemoteViews(context.packageName, R.layout.widget_focus)
        val sealed = state.isAnyLockActive()
        views.setTextViewText(
            R.id.widgetStatus,
            lines.joinToString("\n").ifEmpty { context.getString(R.string.widget_nothing_sealed) }
        )
        views.setTextViewText(R.id.widgetButton, if (startHere) "Seal all" else context.getString(R.string.widget_open))
        views.setTextColor(R.id.widgetStatus, context.getColor(if (sealed) R.color.stone else R.color.stone_dark))
        views.setInt(
            R.id.widgetContainer, "setBackgroundResource",
            if (sealed) R.drawable.widget_sealed else R.drawable.widget_open
        )

        // The widget can only ever start a lock; anything else opens the app.
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val tap = if (startHere) {
            val start = Intent(context, SeastoneWidget::class.java).setAction(ACTION_START_FOCUS)
            PendingIntent.getBroadcast(context, 0, start, flags)
        } else {
            PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), flags)
        }
        views.setOnClickPendingIntent(R.id.widgetButton, tap)
        views.setOnClickPendingIntent(R.id.widgetContainer, tap)

        appWidgetManager.updateAppWidget(appWidgetId, views)
    }
}
