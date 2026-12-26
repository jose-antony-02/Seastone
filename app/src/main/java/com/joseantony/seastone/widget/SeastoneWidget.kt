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
import com.joseantony.seastone.focus.Blocker
import com.joseantony.seastone.focus.DeviceSignals
import com.joseantony.seastone.focus.FocusState
import com.joseantony.seastone.focus.Seals
import com.joseantony.seastone.focus.counted
import com.joseantony.seastone.service.SeastoneAccessibilityService
import com.joseantony.seastone.ui.Times

class SeastoneWidget : AppWidgetProvider() {

    companion object {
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
        val sealedApps = Blocker.yourApps(context).count { Seals.get(context).shut(it) != null }
        val lines = listOfNotNull(
            "${counted(sealedApps, "app")} sealed".takeIf { sealedApps > 0 },
            state.sessionEndsAt()?.let { "Timer until ${Times.clock(context, it)}" },
            state.nightEndsAt()?.let { "Night seal until ${Times.clock(context, it)}" },
            state.overrideEndsAt()?.takeIf { state.isAnyLockActive() || sealedApps > 0 }
                ?.let { "Emergency apps open until ${Times.clock(context, it)}" }
        )
        // The widget cannot be held, so it only asks: the app then confirms.
        val startHere = state.nightEndsAt() == null && state.overrideEndsAt() == null &&
            canStart(context, state) && Blocker.leftToSeal(context).isNotEmpty()

        val views = RemoteViews(context.packageName, R.layout.widget_focus)
        val sealed = state.isAnyLockActive() || sealedApps > 0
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

        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val open = Intent(context, MainActivity::class.java)
        if (startHere) open.putExtra(MainActivity.EXTRA_SEAL_ALL, true)
        val tap = PendingIntent.getActivity(context, if (startHere) 1 else 0, open, flags)
        views.setOnClickPendingIntent(R.id.widgetButton, tap)
        views.setOnClickPendingIntent(R.id.widgetContainer, tap)

        appWidgetManager.updateAppWidget(appWidgetId, views)
    }
}
