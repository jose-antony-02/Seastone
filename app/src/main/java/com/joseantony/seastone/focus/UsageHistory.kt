package com.joseantony.seastone.focus

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import com.joseantony.seastone.AppMonitorService
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/**
 * Android's own usage records, used only when the user granted Usage access.
 * Nothing here is needed for limits to work.
 */
object UsageHistory {
    private const val DAY = 24 * 60 * 60_000L

    /** Average minutes a day over the last 7 days for every app, or null when unknown. */
    fun averages(context: Context): Map<String, Long>? {
        if (!AppMonitorService.hasUsageAccess(context)) return null
        val now = System.currentTimeMillis()
        return manager(context).queryAndAggregateUsageStats(now - 7 * DAY, now)
            .mapValues { it.value.totalTimeInForeground / 7 / 60_000 }
    }

    /** Average minutes a day over the last 7 days, or null when unknown. */
    fun averageMinutes(context: Context, packageName: String): Long? =
        averages(context)?.let { it[packageName] ?: 0L }

    /** One day of "Your week". [minutes] is null when the phone kept no record. */
    data class Day(val name: String, val minutes: Long?)

    /**
     * Minutes on [apps] for each of the last 7 days, today last, or null when
     * the phone has no records at all. Android keeps them for a few days only.
     */
    fun week(context: Context, apps: Set<String>): List<Day>? {
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        fun startOf(date: LocalDate) = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val events = events(context, startOf(today.minusDays(6)), now)
        val first = events.firstOrNull()?.third ?: return null
        return (6L downTo 0L).map { ago ->
            val date = today.minusDays(ago)
            val from = startOf(date)
            val to = minOf(startOf(date.plusDays(1)), now)
            val name = date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())
            if (to <= first) {
                Day(name, null)
            } else {
                val ofDay = events.filter { it.third >= from && it.third < to }
                Day(name, foregroundTime(ofDay, apps, from, to).values.sum() / 60_000)
            }
        }
    }

    private fun events(context: Context, from: Long, to: Long): List<Triple<String, Int, Long>> {
        val records = manager(context).queryEvents(from, to)
        val event = UsageEvents.Event()
        val events = mutableListOf<Triple<String, Int, Long>>()
        while (records.hasNextEvent()) {
            records.getNextEvent(event)
            events.add(Triple(event.packageName.orEmpty(), event.eventType, event.timeStamp))
        }
        return events
    }

    /**
     * Time each of [apps] was in front between [from] and [to], from a list of
     * (package, event type, time) in time order.
     */
    fun foregroundTime(
        events: List<Triple<String, Int, Long>>,
        apps: Set<String>,
        from: Long,
        to: Long
    ): Map<String, Long> {
        val since = HashMap<String, Long>()
        val total = HashMap<String, Long>()
        fun stop(name: String, at: Long) {
            val start = since.remove(name) ?: return
            total[name] = (total[name] ?: 0L) + (at - start).coerceAtLeast(0)
        }
        val seen = HashSet<String>()
        for ((name, type, time) in events) {
            when {
                type == UsageEvents.Event.SCREEN_NON_INTERACTIVE -> since.keys.toList().forEach { stop(it, time) }
                name !in apps -> Unit
                type == UsageEvents.Event.ACTIVITY_RESUMED -> {
                    seen.add(name)
                    since.getOrPut(name) { time }
                }
                type == UsageEvents.Event.ACTIVITY_PAUSED -> {
                    // Already in front when the period began.
                    if (seen.add(name)) since[name] = from
                    stop(name, time)
                }
            }
        }
        since.keys.toList().forEach { stop(it, to) }
        return total
    }

    /** Adds the time the service did not see, for example after it was stopped. */
    fun addMissedTime(context: Context, limits: Limits, state: FocusState, counted: Long) {
        val apps = limits.limitedApps()
        if (apps.isEmpty() || counted == 0L || !AppMonitorService.hasUsageAccess(context)) return
        val wall = System.currentTimeMillis()
        // The records use the phone's clock, which may differ from ours.
        val offset = wall - state.now()
        val from = maxOf(counted, limits.startOfToday()) + offset
        if (from >= wall) return

        val events = events(context, from, wall)
        foregroundTime(events, apps, from, wall).forEach { (name, millis) ->
            limits.addMissedTime(name, millis)
        }
        limits.markCounted()
    }

    private fun manager(context: Context) =
        context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
}
