package com.joseantony.seastone.ui

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.joseantony.seastone.focus.Blocker
import com.joseantony.seastone.focus.Choice
import com.joseantony.seastone.focus.FocusController
import com.joseantony.seastone.focus.FocusState
import com.joseantony.seastone.focus.Limit
import com.joseantony.seastone.focus.Limits
import com.joseantony.seastone.focus.Seals
import com.joseantony.seastone.focus.Shut
import com.joseantony.seastone.focus.UsageHistory
import com.joseantony.seastone.focus.counted
import com.joseantony.seastone.service.SeastoneAccessibilityService
import com.joseantony.seastone.ui.theme.BackLink
import com.joseantony.seastone.ui.theme.BigButton
import com.joseantony.seastone.ui.theme.HEX_WIDTH
import com.joseantony.seastone.ui.theme.HexMark
import com.joseantony.seastone.ui.theme.HexStone
import com.joseantony.seastone.ui.theme.Headline
import com.joseantony.seastone.ui.theme.Label
import com.joseantony.seastone.ui.theme.Screen
import com.joseantony.seastone.ui.theme.Sea
import com.joseantony.seastone.ui.theme.body

/** What one app's page shows. */
data class AppPage(
    val name: String,
    /** "45 min today, opened 12 times." and what is usual; null without access. */
    val today: String? = null,
    val usual: String? = null,
    val choice: Choice = Choice.OPEN,
    /** "Change the limit: 30 min" or "Change the times: 9 AM to 6 PM". */
    val change: String? = null,
    /** Seconds for which sealing can still be undone. */
    val undoSeconds: Int = 0,
    /** Said when something else than the choice still holds the app. */
    val note: String? = null,
    /** Set once unsealing was asked for: what comes back after midnight. */
    val waiting: String? = null,
    /** In first setup, the label of the button that goes on. */
    val next: String? = null
)

class AppActions(
    val choose: (Choice) -> Unit = {},
    /** Opens the page for the limit or the times. */
    val change: () -> Unit = {},
    val undo: () -> Unit = {},
    val unseal: () -> Unit = {},
    val keepSealed: () -> Unit = {},
    val next: () -> Unit = {},
    val back: () -> Unit = {}
)

/** One app and what Seastone should do with it. */
class AppActivity : AppCompatActivity() {

    private val lockSetup = LockSetup(this)
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var target: String
    private var page by mutableStateOf<AppPage?>(null)
    private var use: Pair<String, String?>? = null

    /** The apps still to be set up, when several were just picked. */
    private val queue: List<String>? get() = intent.getStringArrayListExtra(EXTRA_QUEUE)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val name = intent.getStringExtra(EXTRA_PACKAGE)
        if (name == null || !Blocker.canLimit(this, name)) {
            Toast.makeText(this, "This app is always open", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        target = name
        val actions = AppActions(
            choose = ::choose,
            change = {
                open(if (Seals.get(this).choice(target) == Choice.SET_TIMES) Choice.SET_TIMES else Choice.LIMIT)
            },
            undo = { change { it.undo(target) } },
            unseal = { change { it.unseal(target) } },
            keepSealed = { change { it.seal(target) } },
            next = {
                queue?.let { next(this, it) }
                finish()
            },
            back = ::finish
        )
        setContent { page?.let { AppScreen(it, actions) } }
    }

    override fun onResume() {
        super.onResume()
        render()
        readUse()
    }

    /** "45 min today, opened 12 times." once the records have been read. */
    private fun readUse() {
        UsageHistory.background.execute {
            val read = try {
                UsageHistory.history(this)?.let { days ->
                    val use = days.last().apps[target] ?: UsageHistory.AppUse()
                    "${TimeReport.used(use.minutes)} today, opened ${counted(use.opens, "time")}." to
                        UsageHistory.usual(days, target)?.let { "Usually ${TimeReport.used(it)} a day." }
                }
            } catch (e: RuntimeException) {
                Log.w("AppActivity", "Could not read the usage records", e)
                null
            }
            runOnUiThread {
                use = read
                if (!isDestroyed) render()
            }
        }
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacksAndMessages(null)
    }

    private fun change(action: (Seals) -> Unit) {
        FocusController.change(this, action)
        render()
    }

    private fun open(choice: Choice) {
        val screen = if (choice == Choice.SET_TIMES) SetTimesActivity::class.java else LimitActivity::class.java
        startActivity(
            Intent(this, screen).putExtra(EXTRA_PACKAGE, target).putExtra(EXTRA_SETTING_UP, queue != null)
        )
    }

    private fun choose(choice: Choice) {
        val alreadySealed = (Seals.get(this).plan(target).sealed)
        when (choice) {
            // A limit and set times are saved on their own pages.
            Choice.SET_TIMES, Choice.LIMIT -> open(choice)
            Choice.OPEN -> change { it.open(target) }
            Choice.SEALED -> if (alreadySealed) {
                change { it.seal(target) }
            } else {
                lockSetup.beforeLock {
                    change {
                        it.seal(target)
                        // First setup goes on to the Emergency apps, so it is not over yet.
                        if (queue == null) Limits.get(this).finishSetup()
                    }
                    if (!SeastoneAccessibilityService.isEnabled(this)) {
                        Toast.makeText(this, NEEDS_ACCESSIBILITY, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    private fun render() {
        val seals = Seals.get(this)
        val plan = seals.plan(target)
        val choice = seals.choice(target)
        val undo = seals.undoSeconds(target)
        val limit = seals.futureLimit(target)
        val shut = seals.shut(target)
        page = AppPage(
            name = label(),
            today = use?.first,
            usual = use?.second,
            choice = choice,
            change = when (choice) {
                Choice.LIMIT -> "Change the limit: ${short(limit!!)}"
                Choice.SET_TIMES -> "Change the times: ${SealText.window(this, plan.times!!)}"
                else -> null
            },
            undoSeconds = undo,
            note = when {
                choice == Choice.SEALED -> null
                shut?.why == Shut.Why.SET_TIMES && choice != Choice.SET_TIMES ->
                    "Its old set times still apply until ${Times.clock(this, shut.until!!)}."
                choice != Choice.LIMIT && Limits.get(this).limitFor(target) != null ->
                    "Its old daily limit still applies until midnight."
                else -> null
            },
            waiting = if (plan.sealed && plan.sealEnds != null) after(choice, plan, limit) else null,
            next = queue?.let { if (it.isEmpty()) "Done" else "Next app" }
        )
        handler.removeCallbacksAndMessages(null)
        val change = seals.nextChange()?.let { (it - FocusState.get(this).now()).coerceAtLeast(0) + 500 }
        val wait = if (undo > 0) 1000L else change
        wait?.let { handler.postDelayed(::render, it) }
    }

    private fun after(choice: Choice, plan: com.joseantony.seastone.focus.SealPlan, limit: Limit?): String =
        when (choice) {
            Choice.LIMIT -> limit!!.minutes?.let { "After midnight, your $it minute limit is back." }
                ?: "After midnight, your daily limit is back."
            Choice.SET_TIMES -> "After midnight, it is sealed from " +
                "${SealText.window(this, plan.times!!)}, ${SealText.days(plan.times.days)}."
            else -> "After midnight, it is open."
        }

    private fun short(limit: Limit): String =
        limit.minutes?.let { Times.duration(it * 60_000L) } ?: LimitText.of(limit)

    private fun label(): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(target, 0)).toString()
    } catch (e: PackageManager.NameNotFoundException) {
        target
    }

    companion object {
        const val EXTRA_PACKAGE = "limit_package"
        const val EXTRA_QUEUE = "app_queue"
        /** Set on the limit and times pages while first setup is going on. */
        const val EXTRA_SETTING_UP = "setting_up"
        const val NEEDS_ACCESSIBILITY = "Switch on Seastone in Accessibility so that it can seal apps."

        fun intent(context: Context, packageName: String): Intent =
            Intent(context, AppActivity::class.java).putExtra(EXTRA_PACKAGE, packageName)

        /** Sets up the next app; after the last one, first setup chooses Emergency apps. */
        fun next(context: Context, queue: List<String>) {
            val first = queue.firstOrNull()
            if (first != null) {
                context.startActivity(
                    intent(context, first).putStringArrayListExtra(EXTRA_QUEUE, ArrayList(queue.drop(1)))
                )
            } else if (!Limits.get(context).setupFinished) {
                context.startActivity(Intent(context, EmergencyAppsActivity::class.java))
            }
        }
    }
}

private val CHOICES = listOf(
    Triple(Choice.SEALED, "Sealed", "Shut day and night, until you unseal it"),
    Triple(Choice.SET_TIMES, "Sealed at set times", "Shut between times you pick, on the days you pick"),
    Triple(Choice.LIMIT, "Daily limit", "Some minutes a day, then shut until midnight"),
    Triple(Choice.OPEN, "Open", "No rules")
)

@Composable
fun AppScreen(page: AppPage, actions: AppActions) =
    if (page.waiting != null) WaitingScreen(page, actions) else ChoiceScreen(page, actions)

@Composable
private fun ChoiceScreen(page: AppPage, actions: AppActions) = Screen {
    BackLink("Home", actions.back)
    Headline(page.name, 56, modifier = Modifier.padding(top = 12.dp))
    page.today?.let { Label(it, body(17), Modifier.padding(top = 8.dp).testTag("tvAppToday")) }
    page.usual?.let { Label(it, body(17)) }
    Label("What should Seastone do?", body(16, weight = FontWeight.Bold), Modifier.padding(top = 24.dp, bottom = 12.dp))
    CHOICES.forEach { (choice, title, text) ->
        ChoiceRow(title, text, page.choice == choice, "choice:${choice.name}") { actions.choose(choice) }
        Spacer(Modifier.height(8.dp))
    }
    page.note?.let { Label(it, body(16, weight = FontWeight.Bold), Modifier.padding(top = 4.dp).testTag("tvAppNote")) }
    Spacer(Modifier.height(20.dp))
    if (page.undoSeconds > 0) {
        BigButton(
            "Undo (${page.undoSeconds} seconds left)", Sea.Lime, Sea.Dark, actions.undo,
            Modifier.testTag("btnUndo")
        )
    } else if (page.choice == Choice.SEALED) {
        BigButton("Unseal at midnight", Sea.Stone, Sea.Dark, actions.unseal, Modifier.testTag("btnUnseal"), outline = Sea.Dark)
    } else if (page.change != null) {
        BigButton(page.change, Sea.Lime, Sea.Dark, actions.change, Modifier.testTag("btnChange"))
    }
    Label(
        if (page.undoSeconds > 0) {
            "Sealed by mistake? Undo works for one minute. After that, unsealing starts at midnight."
        } else {
            "A new rule starts now. An old rule stops at midnight."
        },
        body(16), Modifier.fillMaxWidth().padding(top = 16.dp), TextAlign.Center
    )
    page.next?.let {
        Spacer(Modifier.weight(1f))
        Spacer(Modifier.height(16.dp))
        BigButton(it, Sea.Dark, Sea.Lime, actions.next, Modifier.testTag("btnNextApp"))
    }
}

/** One of the four choices; the whole row is the button. */
@Composable
private fun ChoiceRow(title: String, text: String, chosen: Boolean, tag: String, onClick: () -> Unit) {
    val color = if (chosen) Sea.Stone else Sea.Dark
    Row(
        Modifier.fillMaxWidth().background(if (chosen) Sea.Dark else Sea.Light)
            .selectable(chosen, role = Role.RadioButton, onClick = onClick).testTag(tag)
            .heightIn(min = 78.dp).padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Label(title, body(18, color, FontWeight.Bold))
            Label(text, body(15, color))
        }
        Box(Modifier.clearAndSetSemantics { }) { HexMark(chosen, onDark = chosen) }
    }
}

@Composable
private fun WaitingScreen(page: AppPage, actions: AppActions) = Screen(Sea.Dark) {
    BackLink(page.name, actions.back, Sea.Stone)
    Spacer(Modifier.weight(1f))
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
        val radius = min(maxWidth / HEX_WIDTH, 150.dp)
        HexStone(radius, Sea.Lime) { Lock(radius * 0.8f) }
    }
    Headline("Opens at midnight", 56, Sea.Stone)
    Label(
        "You asked to unseal ${page.name}. It stays sealed until then, so a weak moment cannot open it.",
        body(17, Sea.Stone), Modifier.padding(top = 12.dp)
    )
    Spacer(Modifier.height(20.dp))
    BigButton("Keep it sealed", Sea.Lime, Sea.Dark, actions.keepSealed, Modifier.testTag("btnKeepSealed"))
    Label(
        page.waiting.orEmpty(), body(16, Sea.Stone),
        Modifier.fillMaxWidth().padding(top = 16.dp).testTag("tvAfterMidnight"), TextAlign.Center
    )
    page.next?.let {
        Spacer(Modifier.height(16.dp))
        BigButton(it, Sea.DarkStone, Sea.Stone, actions.next, Modifier.testTag("btnNextApp"))
    }
}
