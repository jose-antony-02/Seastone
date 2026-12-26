package com.joseantony.seastone.ui

import com.joseantony.seastone.ui.theme.FitText
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.foundation.clickable
import android.util.Log
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.joseantony.seastone.AppMonitorService
import com.joseantony.seastone.data.AppDatabase
import com.joseantony.seastone.focus.Blocker
import com.joseantony.seastone.focus.UsageHistory
import com.joseantony.seastone.focus.counted
import com.joseantony.seastone.ui.theme.BackLink
import com.joseantony.seastone.ui.theme.BigButton
import com.joseantony.seastone.ui.theme.Headline
import com.joseantony.seastone.ui.theme.Label
import com.joseantony.seastone.ui.theme.Screen
import com.joseantony.seastone.ui.theme.Sea
import com.joseantony.seastone.ui.theme.body
import com.joseantony.seastone.ui.theme.display
import com.joseantony.seastone.ui.theme.hexPath
import com.joseantony.seastone.ui.theme.largeText

data class WeekState(
    /** Null when there is nothing true to draw; [message] then says why. */
    val days: List<UsageHistory.Day>?,
    val message: String?,
    val needsAccess: Boolean,
    val neverMinds: Int,
    val nights: Int,
    val emergencies: Int,
    /** For each of [days], each app's name and time, most used first. */
    val apps: List<List<Pair<String, String>>> = emptyList()
)

/** "Last 7 days": one stone for each half hour on the picked apps. */
class StatsActivity : AppCompatActivity() {

    private var week by mutableStateOf<WeekState?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            week?.let { WeekScreen(it, { Permissions.openUsageAccess(this) }, ::finish) }
        }
    }

    override fun onResume() {
        super.onResume()
        UsageHistory.background.execute {
            val loaded = load()
            runOnUiThread { week = loaded }
        }
    }

    private fun load(): WeekState {
        val database = AppDatabase.getInstance(this)
        val stats = database.getWeeklyStats()
        val apps = Blocker.yourApps(this)
        val access = AppMonitorService.hasUsageAccess(this)
        val history = try {
            if (access && apps.isNotEmpty()) UsageHistory.history(this)?.takeLast(7) else null
        } catch (e: RuntimeException) {
            Log.w("StatsActivity", "Could not read the usage records", e)
            null
        }?.takeIf { week -> week.any { it.known } }
        val days = history?.map {
            UsageHistory.Day(SealText.dayName(it.date.dayOfWeek), it.minutes(apps).takeIf { _ -> it.known })
        }
        val each = history.orEmpty().map { day ->
            TimeReport.today(this, listOf(day), apps).let { it.yours.filter { app -> app.minutes > 0 } + it.others }
                .map { it.name to TimeReport.used(it.minutes) }
        }
        val message = when {
            !access -> "Allow Usage access to see how long you used your apps."
            apps.isEmpty() -> "Pick some apps first. Then this page fills up."
            days == null -> "No data yet. Come back tomorrow."
            else -> null
        }
        return WeekState(
            days, message, !access,
            stats.sumOf { it.neverMinds }, stats.count { it.nightSealed },
            stats.sumOf { it.emergencyOverrides },
            each
        )
    }
}

private const val STONE_MINUTES = 30
private const val MOST_STONES = 12

@Composable
fun WeekScreen(state: WeekState, onAccess: () -> Unit, onBack: () -> Unit) = Screen {
    BackLink("Back", onBack)
    val days = state.days
    if (days == null) {
        Headline("Last 7 days", 56, modifier = Modifier.padding(top = 8.dp))
        Label(state.message.orEmpty(), body(18), Modifier.padding(top = 16.dp).testTag("tvWeekMessage"))
        if (state.needsAccess) {
            Spacer(Modifier.height(24.dp))
            BigButton("Allow Usage access", Sea.Dark, Sea.Lime, onAccess)
        }
    } else {
        val total = days.sumOf { it.minutes ?: 0L }
        Headline(
            "${TimeReport.used(total)}\non your apps",
            56, modifier = Modifier.padding(top = 8.dp)
        )
        Label("Each stone is 30 minutes. Fewer is better.", body(17), Modifier.padding(top = 12.dp))
        if (days.any { it.minutes == null }) {
            Label("A dash means the phone kept no record for that day.", body(15), Modifier.padding(top = 4.dp))
        }
        var chosen by remember { mutableStateOf<Int?>(null) }
        Label("Tap a day to see its apps.", body(15), Modifier.padding(top = 4.dp))
        Wall(days) { chosen = it }
        chosen?.let { index ->
            val day = days[index]
            val total = day.minutes
            Label(
                "${day.name}: ${if (total == null) "no record" else TimeReport.used(total)}",
                body(18, weight = FontWeight.Bold),
                Modifier.padding(top = 20.dp, bottom = 4.dp).testTag("tvDayTotal")
            )
            state.apps.getOrNull(index).orEmpty().forEach { (name, time) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    FitText(name, body(17), box = Modifier.weight(1f))
                    Label(time, body(17, weight = FontWeight.Bold))
                }
            }
        }
    }
    Spacer(Modifier.height(32.dp))
    val facts = listOf(
        state.neverMinds to if (state.neverMinds == 1) "time you said never mind" else "times you said never mind",
        state.nights to if (state.nights == 1) "night sealed" else "nights sealed",
        state.emergencies to if (state.emergencies == 1) "emergency use" else "emergency uses"
    )
    if (largeText()) {
        facts.forEach { (number, words) -> Label("$number $words", body(18, weight = FontWeight.Bold)) }
    } else {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
            facts.forEach { (number, words) ->
                Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                    Label("$number", display(48, Sea.Dark))
                    Label(words, body(15))
                }
            }
        }
    }
}

/** A column of stones for each day. */
@Composable
private fun Wall(days: List<UsageHistory.Day>, onDay: (Int) -> Unit) {
    val stones = days.map { day -> day.minutes?.let { ((it + STONE_MINUTES / 2) / STONE_MINUTES).toInt() } }
    val height = ((stones.maxOfOrNull { it ?: 0 } ?: 0) + 1).coerceIn(6, MOST_STONES)
    Row(Modifier.fillMaxWidth().padding(top = 32.dp), Arrangement.spacedBy(4.dp), Alignment.Bottom) {
        days.forEachIndexed { index, day ->
            val said = day.minutes?.let { counted(it.toInt(), "minute") } ?: "no record"
            Column(
                Modifier.weight(1f).clickable(onClickLabel = "See its apps") { onDay(index) }
                    .testTag("day$index").semantics(mergeDescendants = true) {
                    contentDescription = "${day.name}: $said"
                },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val filled = stones[index]
                // 0.866 is the width of a pointed-top hexagon for its height.
                Canvas(Modifier.fillMaxWidth().aspectRatio(0.866f / (1 + (height - 1)))) {
                    val stone = androidx.compose.ui.geometry.Size(size.width, size.width / 0.866f)
                    for (level in 0 until height) {
                        val top = size.height - stone.height - level * stone.height
                        drawContext.transform.translate(0f, top)
                        val path = hexPath(stone, 0.75.dp.toPx())
                        if (filled != null && level < filled) {
                            drawPath(path, Sea.Dark)
                        } else if (filled != null) {
                            drawPath(path, Sea.Line, style = Stroke(1.dp.toPx()))
                        }
                        drawContext.transform.translate(0f, -top)
                    }
                }
                Label(
                    if (filled == null) "\u2013" else day.name.take(1), body(16, weight = FontWeight.Bold),
                    Modifier.padding(top = 10.dp), TextAlign.Center
                )
            }
        }
    }
}
