package com.joseantony.seastone.ui

import com.joseantony.seastone.ui.theme.FitText
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.joseantony.seastone.data.AppDatabase
import com.joseantony.seastone.focus.Blocker
import com.joseantony.seastone.focus.UsageHistory
import com.joseantony.seastone.ui.theme.BackLink
import com.joseantony.seastone.ui.theme.BigButton
import com.joseantony.seastone.ui.theme.HEX_WIDTH
import com.joseantony.seastone.ui.theme.HexStone
import com.joseantony.seastone.ui.theme.Headline
import com.joseantony.seastone.ui.theme.Label
import com.joseantony.seastone.ui.theme.Screen
import com.joseantony.seastone.ui.theme.Sea
import com.joseantony.seastone.ui.theme.body
import com.joseantony.seastone.ui.theme.display
import com.joseantony.seastone.ui.theme.largeText
import java.time.LocalDate

sealed interface TimeState {
    object Loading : TimeState
    object NeedsAccess : TimeState
    object Unreadable : TimeState
    /** Asked before the first look of the day. */
    data class Guess(val minutes: Long) : TimeState
    data class Shown(val today: Today, val guessed: Long?, val real: Long) : TimeState
}

class TimeActions(
    val access: () -> Unit = {},
    val step: (Long) -> Unit = {},
    val reveal: () -> Unit = {},
    val skip: () -> Unit = {},
    val openYours: (String) -> Unit = {},
    val openOther: (UsedApp) -> Unit = {},
    val week: () -> Unit = {},
    val back: () -> Unit = {}
)

/** "Your time": today, app by app. */
class TimeActivity : AppCompatActivity() {

    private var state by mutableStateOf<TimeState>(TimeState.Loading)
    private var today: Today? = null

    private val prefs by lazy { getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val actions = TimeActions(
            access = { Permissions.openUsageAccess(this) },
            step = { by ->
                (state as? TimeState.Guess)?.let {
                    state = TimeState.Guess((it.minutes + by).coerceIn(0, MOST_MINUTES))
                }
            },
            reveal = { (state as? TimeState.Guess)?.let { answer(it.minutes) } },
            skip = { answer(SKIPPED) },
            openYours = { startActivity(AppActivity.intent(this, it)) },
            openOther = ::offerToAdd,
            week = { startActivity(Intent(this, StatsActivity::class.java)) },
            back = ::finish
        )
        setContent { TimeScreen(state, actions) }
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        UsageHistory.background.execute {
            val result = try {
                val days = UsageHistory.history(this)
                if (days == null) null to TimeState.NeedsAccess
                else TimeReport.today(this, days, Blocker.yourApps(this)) to null
            } catch (e: RuntimeException) {
                Log.w("TimeActivity", "Could not read the usage records", e)
                null to TimeState.Unreadable
            }
            runOnUiThread {
                today = result.first
                val failed = result.second
                if (failed != null) state = failed else show()
            }
        }
    }

    private fun show() {
        val today = today ?: return
        val asked = prefs.getString(KEY_DAY, null) == LocalDate.now().toString()
        state = when {
            // Below this there is almost nothing to guess, and the day's question is kept.
            asked || today.total < WORTH_GUESSING -> shown(today)
            state is TimeState.Guess -> state
            // Start at what is usual, in steps of a quarter hour.
            else -> TimeState.Guess(today.usual?.let { (it + 7) / STEP * STEP } ?: 60)
        }
    }

    private fun shown(today: Today): TimeState.Shown {
        val answered = prefs.getString(KEY_DAY, null) == LocalDate.now().toString()
        val guess = prefs.getLong(KEY_GUESS, SKIPPED).takeIf { answered && it != SKIPPED }
        return TimeState.Shown(today, guess, prefs.getLong(KEY_REAL, today.total))
    }

    /** Keeps the guess with the time it was compared against, for the rest of the day. */
    private fun answer(guess: Long) {
        val today = today ?: return
        prefs.edit().putString(KEY_DAY, LocalDate.now().toString())
            .putLong(KEY_GUESS, guess).putLong(KEY_REAL, today.total).apply()
        state = shown(today)
    }

    private fun offerToAdd(app: UsedApp) {
        if (!Blocker.canLimit(this, app.packageName)) {
            Toast.makeText(this, "${app.name} is always open", Toast.LENGTH_LONG).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Add ${app.name} to your apps?")
            .setMessage("Then you can seal it or give it a limit.")
            .setPositiveButton("Add") { _, _ ->
                AppDatabase.getInstance(this).addBlockedApp(app.packageName)
                startActivity(AppActivity.intent(this, app.packageName))
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    companion object {
        const val PREFS_NAME = "SeastoneTime"
        private const val KEY_DAY = "guess_day"
        private const val KEY_GUESS = "guess_minutes"
        private const val KEY_REAL = "guess_real_minutes"
        private const val SKIPPED = -1L
        const val STEP = 15L
        private const val WORTH_GUESSING = 15L

        /** Today's time should stay hidden until the user has guessed it or skipped. */
        fun guessDue(context: Context, minutes: Long): Boolean = minutes >= WORTH_GUESSING &&
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_DAY, null) != LocalDate.now().toString()
        private const val MOST_MINUTES = 24 * 60L
    }
}

@Composable
fun TimeScreen(state: TimeState, actions: TimeActions) = when (state) {
    is TimeState.Guess -> GuessScreen(state.minutes, actions)
    is TimeState.Shown -> ReportScreen(state, actions)
    else -> Screen {
        BackLink("Home", actions.back)
        Headline("Your time", 56, modifier = Modifier.padding(top = 8.dp))
        Label(
            when (state) {
                TimeState.NeedsAccess ->
                    "Seastone needs Usage access to count your minutes. The numbers stay on your phone."
                TimeState.Unreadable -> "Your phone's records could not be read."
                else -> "Counting your minutes\u2026"
            },
            body(18), Modifier.padding(top = 16.dp).testTag("tvTimeMessage")
        )
        if (state == TimeState.NeedsAccess) {
            Spacer(Modifier.height(24.dp))
            BigButton("Allow Usage access", Sea.Dark, Sea.Lime, actions.access, Modifier.testTag("btnUsageAccess"))
        }
    }
}

@Composable
private fun GuessScreen(minutes: Long, actions: TimeActions) = Screen(Sea.Dark) {
    BackLink("Home", actions.back, Sea.Stone)
    Headline("How long today?", 56, Sea.Stone, Modifier.padding(top = 12.dp))
    Label(
        "Guess your time on your apps before you look.", body(17, Sea.Stone), Modifier.padding(top = 12.dp)
    )
    val hours = minutes / 60
    val rest = (minutes % 60).toString().padStart(2, '0')
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 20.dp)) {
        val radius = min((maxWidth - 128.dp) / HEX_WIDTH, 122.dp)
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            GuessStep("\u221215", "15 minutes less") { actions.step(-TimeActivity.STEP) }
            HexStone(radius, Sea.Lime) {
                Column(
                    Modifier.semantics(mergeDescendants = true) {
                        contentDescription = "My guess: ${TimeReport.used(minutes)}"
                    },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    FitText(
                        if (hours > 0) "$hours\u00a0H\u00a0$rest" else "$minutes\u00a0MIN",
                        display((radius.value * 0.56f).toInt(), lineHeight = 1.1f), Modifier.testTag("tvGuess"),
                        Modifier.padding(horizontal = 8.dp)
                    )
                    Label("my guess", body(17, weight = FontWeight.SemiBold))
                }
            }
            GuessStep("+15", "15 minutes more") { actions.step(TimeActivity.STEP) }
        }
    }
    Spacer(Modifier.weight(1f))
    Spacer(Modifier.height(24.dp))
    BigButton("Show me the real time", Sea.Lime, Sea.Dark, actions.reveal, Modifier.testTag("btnReveal"))
    Spacer(Modifier.height(12.dp))
    BigButton("Skip today", Sea.DarkStone, Sea.Stone, actions.skip, Modifier.testTag("btnSkipGuess"))
}

@Composable
private fun GuessStep(text: String, description: String, onClick: () -> Unit) {
    Box(
        Modifier.size(56.dp).background(Sea.DarkStone)
            .clickable(onClickLabel = description, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) { Label(text, body(17, Sea.Stone, FontWeight.Bold)) }
}

@Composable
private fun ReportScreen(state: TimeState.Shown, actions: TimeActions) = Screen {
    val today = state.today
    BackLink("Home", actions.back)
    Headline("${TimeReport.used(today.total)}\ntoday", 56, modifier = Modifier.padding(top = 8.dp))
    state.guessed?.let { guess ->
        Label(
            "You guessed ${TimeReport.used(guess)}. ${TimeReport.guessResult(guess, state.real)}",
            body(17, weight = FontWeight.SemiBold),
            Modifier.padding(top = 10.dp).fillMaxWidth().background(Sea.Lime).padding(14.dp).testTag("tvGuessResult")
        )
    }
    Part("Your apps")
    if (today.yours.isEmpty()) Label("You have not picked any apps yet.", body(16))
    val most = today.yours.maxOfOrNull { it.minutes } ?: 0
    today.yours.forEach { app ->
        UsedCard(app, if (most == 0L) 0f else app.minutes / most.toFloat()) { actions.openYours(app.packageName) }
        Spacer(Modifier.height(8.dp))
    }
    if (today.others.isNotEmpty()) Part("Other apps")
    today.others.forEach { app ->
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .clickable(onClickLabel = "Add to your apps", role = Role.Button) { actions.openOther(app) }
                .testTag("other:${app.packageName}").padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FitText(app.name, body(17), box = Modifier.weight(1f))
            Label(TimeReport.used(app.minutes), body(17, weight = FontWeight.Bold))
        }
    }
    Spacer(Modifier.weight(1f))
    Spacer(Modifier.height(24.dp))
    BigButton(
        "See the last 7 days", Sea.Stone, Sea.Dark, actions.week, Modifier.testTag("btnWeek"), outline = Sea.Dark
    )
}

@Composable
private fun Part(title: String) = Label(
    title, body(17, weight = FontWeight.Bold),
    Modifier.padding(top = 18.dp, bottom = 8.dp).semantics { heading() }
)

/** One of the user's apps, with a bar showing its share. */
@Composable
private fun UsedCard(app: UsedApp, share: Float, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(Sea.Light)
            .clickable(onClickLabel = "Open its page", role = Role.Button, onClick = onClick)
            .testTag("used:${app.packageName}")
    ) {
        val words: @Composable (Modifier) -> Unit = { modifier ->
            Column(modifier) {
                FitText(app.name, body(18, weight = FontWeight.Bold))
                Label(TimeReport.line(app), body(15))
            }
        }
        val time: @Composable () -> Unit = {
            FitText(TimeReport.used(app.minutes).uppercase(), display(34, lineHeight = 1.1f))
        }
        val inside = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)
        if (largeText()) {
            Column(inside) {
                words(Modifier)
                time()
            }
        } else {
            Row(inside, verticalAlignment = Alignment.Top) {
                words(Modifier.weight(1f).padding(end = 12.dp))
                time()
            }
        }
        if (share > 0f) Box(Modifier.fillMaxWidth(share.coerceAtMost(1f)).height(8.dp).background(Sea.Dark))
    }
}
