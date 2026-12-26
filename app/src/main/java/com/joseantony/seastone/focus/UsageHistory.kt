package com.joseantony.seastone.focus

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import com.joseantony.seastone.AppMonitorService
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/**
 * Android's own usage records, used only when the user granted Usage access.
 * Nothing here is needed for limits to work.
 */
object UsageHistory {
    private const val DAY = 24 * 60 * 60_000L
    private const val DAYS_BEFORE = 7L
    private const val SHORTEST_VISIT = 3_000L
    private const val SCREEN_CHANGE = 1_000L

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

    /** One day of the last 7 days. [minutes] is null when the phone kept no record. */
    data class Day(val name: String, val minutes: Long?)

    /** How long one app was in front on a day, and how often it was opened. */
    data class AppUse(val millis: Long = 0, val opens: Int = 0) {
        val minutes: Long get() = millis / 60_000
    }

    /** What the records say about one day. */
    data class DayUse(
        val date: LocalDate,
        /** The phone's records reach into this day. */
        val known: Boolean,
        /** And cover all of it, so it can count towards what is usual. */
        val full: Boolean,
        val apps: Map<String, AppUse>
    ) {
        fun minutes(of: Set<String>): Long = of.sumOf { apps[it]?.minutes ?: 0L }
    }

    /** Reading usage records can be slow, so it is done here. Replaceable in tests. */
    var background: Executor = Executors.newSingleThreadExecutor()

    /**
     * Today and the 7 days before it, oldest first, or null without Usage access.
     * Android keeps these records for a few days only. Not for the main thread.
     */
    fun history(context: Context): List<DayUse>? {
        if (!AppMonitorService.hasUsageAccess(context)) return null
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val from = today.minusDays(DAYS_BEFORE).atStartOfDay(zone).toInstant().toEpochMilli()
        return days(events(context, from, now), today, now, zone)
    }

    fun days(
        events: List<Triple<String, Int, Long>>,
        today: LocalDate,
        now: Long,
        zone: ZoneId
    ): List<DayUse> {
        @Suppress("NAME_SHADOWING")
        val events = powered(events)
        fun startOf(date: LocalDate) = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val first = events.firstOrNull()?.third
        val names = events.mapTo(HashSet()) { it.first }
        val openings = openings(events, now)
        return (DAYS_BEFORE downTo 0L).map { ago ->
            val date = today.minusDays(ago)
            val from = startOf(date)
            val to = minOf(startOf(date.plusDays(1)), now)
            val ofDay = events.filter { it.third >= from && it.third < to }
            val time = foregroundTime(ofDay, names, from, to)
            val opens = openings.filter { it.second >= from && it.second < to }.groupingBy { it.first }.eachCount()
            DayUse(
                date,
                known = first != null && to > first,
                full = first != null && from >= first && ago > 0 && ofDay.isNotEmpty(),
                apps = (time.keys + opens.keys).associateWith { AppUse(time[it] ?: 0L, opens[it] ?: 0) }
            )
        }
    }

    /**
     * Each time an app was opened. A visit shorter than 3 seconds, such as to a
     * sealed app that is closed again, is not one and changes nothing. Coming
     * back within 30 seconds of a visit is the same opening.
     */
    fun openings(events: List<Triple<String, Int, Long>>, now: Long): List<Pair<String, Long>> {
        val opened = mutableListOf<Pair<String, Long>>()
        visits(events, now).groupBy { it.first }.forEach { (name, ofApp) ->
            var left: Long? = null
            for ((_, from, to) in ofApp) {
                if (to - from < SHORTEST_VISIT) continue
                if (left == null || from - left > Limits.RETURN_MILLIS) opened.add(name to from)
                left = to
            }
        }
        return opened.sortedBy { it.second }
    }

    /**
     * When each app was in front, as (package, from, to). Going from one screen
     * of an app to the next leaves a tiny gap, which does not end the visit.
     */
    private fun visits(events: List<Triple<String, Int, Long>>, now: Long): List<Triple<String, Long, Long>> {
        val since = LinkedHashMap<String, Long>()
        val visits = mutableListOf<Triple<String, Long, Long>>()
        val last = HashMap<String, Int>()
        fun end(name: String, at: Long) {
            val from = since.remove(name) ?: return
            last[name] = visits.size
            visits.add(Triple(name, from, at))
        }
        for ((name, type, time) in events) {
            when (type) {
                UsageEvents.Event.SCREEN_NON_INTERACTIVE -> since.keys.toList().forEach { end(it, time) }
                UsageEvents.Event.ACTIVITY_RESUMED -> if (name !in since) {
                    val previous = last[name]?.let { visits[it] }
                    since[name] = if (previous != null && time - previous.third < SCREEN_CHANGE) {
                        visits[last.getValue(name)] = Triple(name, 0L, 0L) // Goes on below.
                        previous.second
                    } else {
                        time
                    }
                }
                UsageEvents.Event.ACTIVITY_PAUSED -> end(name, time)
            }
        }
        since.keys.toList().forEach { end(it, now) }
        return visits
    }

    /** Minutes a day of one app on the earlier full days, or null when there are none. */
    fun usual(days: List<DayUse>, packageName: String): Long? {
        val full = days.filter { it.full }
        return if (full.isEmpty()) null else full.sumOf { it.apps[packageName]?.minutes ?: 0L } / full.size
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
     * A phone that is off shows no app. A shutdown ends every visit. A flat
     * battery records none, so a startup ends them at the last thing recorded.
     */
    private fun powered(events: List<Triple<String, Int, Long>>): List<Triple<String, Int, Long>> {
        var last: Long? = null
        return events.map { event ->
            val (name, type, time) = event
            val ended = when (type) {
                UsageEvents.Event.DEVICE_SHUTDOWN -> time
                UsageEvents.Event.DEVICE_STARTUP -> last ?: time
                else -> null
            }
            last = time
            if (ended == null) event else Triple(name, UsageEvents.Event.SCREEN_NON_INTERACTIVE, ended)
        }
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
        @Suppress("NAME_SHADOWING")
        val events = powered(events)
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
