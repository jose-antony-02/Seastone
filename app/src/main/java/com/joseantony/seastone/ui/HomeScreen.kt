package com.joseantony.seastone.ui

import com.joseantony.seastone.ui.theme.FitText
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.foundation.shape.GenericShape
import com.joseantony.seastone.ui.theme.BigButton
import com.joseantony.seastone.ui.theme.Brand
import com.joseantony.seastone.ui.theme.Card
import com.joseantony.seastone.ui.theme.HEX_WIDTH
import com.joseantony.seastone.ui.theme.HexShape
import com.joseantony.seastone.ui.theme.HexStone
import com.joseantony.seastone.ui.theme.Headline
import com.joseantony.seastone.ui.theme.Honeycomb
import com.joseantony.seastone.ui.theme.Label
import com.joseantony.seastone.ui.theme.Link
import com.joseantony.seastone.ui.theme.Screen
import com.joseantony.seastone.ui.theme.Sea
import com.joseantony.seastone.ui.theme.body
import com.joseantony.seastone.ui.theme.display
import com.joseantony.seastone.ui.theme.hexPath
import com.joseantony.seastone.ui.theme.largeText

/** One app on the home screen. [used] is how much of today's limit is gone, 0 to 1. */
data class AppStone(
    val packageName: String,
    val name: String,
    val note: String,
    val used: Float = 0f,
    val sealed: Boolean = false
)

/** What the home screen shows. */
sealed interface Home {
    /** Something still has to be done: [done] is one value for each of the three steps. */
    data class Setup(val done: List<Boolean>, val emergency: Boolean) : Home

    /** Everything picked is sealed. A [timer] can still be changed or ended. */
    data class AllSealed(
        val until: String,
        val toGo: String,
        /** Package and name of each of the user's apps. */
        val apps: List<Pair<String, String>>,
        val timer: Boolean,
        val emergency: Boolean
    ) : Home

    data class Stones(
        val apps: List<AppStone>,
        /** "10 PM to 10 AM", or null when Night seal is off. */
        val night: String?,
        /** Set while the Emergency apps are open. */
        val notice: String?,
        val emergency: Boolean,
        /** Something is left for Seal all to seal. */
        val canSealAll: Boolean = true,
        /** Seconds for which the last Seal all can be undone. */
        val undoSeconds: Int = 0,
        /** Today's time on the user's apps; null without Usage access. */
        val today: String? = null,
        /** Today's time is still to be guessed, so it is not shown. */
        val guess: Boolean = false
    ) : Home
}

class HomeActions(
    val openApp: (String) -> Unit = {},
    val addApp: () -> Unit = {},
    val sealAll: () -> Unit = {},
    val holdHint: () -> Unit = {},
    val timer: () -> Unit = {},
    val undo: () -> Unit = {},
    val night: () -> Unit = {},
    val time: () -> Unit = {},
    val settings: () -> Unit = {},
    val emergency: () -> Unit = {},
    val doStep: (Int) -> Unit = {},
    val help: () -> Unit = {}
)

@Composable
fun HomeScreen(home: Home, actions: HomeActions) = when (home) {
    is Home.Setup -> SetupScreen(home, actions)
    is Home.AllSealed -> AllSealedScreen(home, actions)
    is Home.Stones -> StonesScreen(home, actions)
}

private val STEPS = listOf(
    "Let it see the open app" to "So it can close the ones you pick. It never saves what you read.",
    "Let it lock the screen" to "For Night seal.",
    "Pick your apps" to "The ones that eat your time."
)

@Composable
private fun SetupScreen(home: Home.Setup, actions: HomeActions) = Screen {
    Brand { Link("Settings", actions.settings, Modifier.testTag("linkSettings")) }
    Headline("Three steps to set up", modifier = Modifier.padding(top = 16.dp, bottom = 32.dp))
    STEPS.forEachIndexed { index, (title, text) ->
        val done = home.done[index]
        Row(
            Modifier.fillMaxWidth().padding(bottom = 28.dp).testTag("step${index + 1}")
                .semantics(mergeDescendants = true) { stateDescription = if (done) "Done" else "Not done yet" }
        ) {
            HexStone(40.dp, if (done) Sea.Dark else Sea.Light) {
                if (done) {
                    Label("\u2713", body(32, Sea.Lime, FontWeight.Bold))
                } else {
                    Label("${index + 1}", display(38, Sea.Dark))
                }
            }
            Spacer(Modifier.width(20.dp))
            Column(Modifier.weight(1f).padding(top = 6.dp)) {
                Label(title, body(20, weight = FontWeight.Bold))
                Label(text, body(16))
            }
        }
    }
    Spacer(Modifier.weight(1f))
    Spacer(Modifier.height(16.dp))
    val next = home.done.indexOf(false) + 1
    if (next > 0) {
        BigButton("Do step $next", Sea.Lime, Sea.Dark, { actions.doStep(next) }, Modifier.testTag("btnStep"))
    }
    if (!home.done[0]) {
        Spacer(Modifier.height(16.dp))
        BigButton(
            "My phone says no. Help me", Sea.Stone, Sea.Dark, actions.help,
            Modifier.testTag("btnPhoneSaysNo"), outline = Sea.Dark
        )
    }
    if (home.emergency) {
        Spacer(Modifier.height(16.dp))
        BigButton("Emergency", Sea.Dark, Sea.Stone, actions.emergency, Modifier.testTag("btnEmergency"))
    }
}

/** Rows of two and three, which nest like a honeycomb. */
internal fun rowsFor(count: Int): List<Int> {
    val rows = mutableListOf<Int>()
    var left = count
    while (left > 0) {
        val row = minOf(left, if (rows.size % 2 == 0) 2 else 3)
        rows.add(row)
        left -= row
    }
    return rows
}

/** The stone radius that fits three across. */
@Composable
private fun Wall(content: @Composable (Dp) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        content(min((maxWidth - 16.dp) / 3 / HEX_WIDTH, 66.dp))
    }
}

@Composable
private fun StonesScreen(home: Home.Stones, actions: HomeActions) = Screen {
    Brand {
        Link("Settings", actions.settings, Modifier.testTag("linkSettings"))
    }
    val sealed = home.apps.count { it.sealed }
    Headline(
        when {
            home.guess -> "How long today?"
            else -> home.today?.let { "$it\ntoday" } ?: "${home.apps.size - sealed} awake\n$sealed sealed"
        },
        64, modifier = Modifier.padding(top = 12.dp)
    )
    Link(
        if (home.guess) "Guess your time" else "See your time for each app",
        actions.time, Modifier.testTag("linkTime")
    )
    home.notice?.let { Label(it, body(17, weight = FontWeight.Bold), Modifier.padding(top = 8.dp)) }
    Spacer(Modifier.height(24.dp))
    if (largeText()) AppList(home, actions) else AppWall(home, actions)
    if (home.undoSeconds > 0) {
        BigButton(
            "Undo (${home.undoSeconds} seconds left)", Sea.Lime, Sea.Dark, actions.undo,
            Modifier.padding(top = 20.dp).testTag("btnUndoAll")
        )
    } else if (home.notice == null) {
        Label(
            if (home.canSealAll) "Tap an app to change its rule. Hold the green stone to seal them all."
            else "Tap a sealed app to unseal it.",
            body(16), Modifier.fillMaxWidth().padding(top = 20.dp, start = 16.dp, end = 16.dp).testTag("tvHint"),
            TextAlign.Center
        )
    }
    Spacer(Modifier.weight(1f))
    Spacer(Modifier.height(16.dp))
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) {
        // With everything sealed already, a timer would add nothing.
        if (home.canSealAll) Link("Seal for a short time", actions.timer, Modifier.testTag("linkTimer"))
        if (home.emergency) Link("Emergency", actions.emergency, Modifier.testTag("btnEmergency"))
    }
    Spacer(Modifier.height(8.dp))
    NightBanner(home.night, actions.night)
}

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.sealStone(shape: Shape, actions: HomeActions) =
    testTag("btnSealAll").clip(shape).combinedClickable(
        role = Role.Button,
        onLongClickLabel = "Seal every app", onLongClick = actions.sealAll,
        onClick = actions.holdHint
    )

@Composable
private fun AppWall(home: Home.Stones, actions: HomeActions) = Wall { radius ->
    // The apps, then "Add app", with Seal all in the middle of the second row.
    val cells = home.apps.map<AppStone, AppStone?> { it } + null
    val middle = minOf(3, cells.size)
    Honeycomb(rowsFor(cells.size + 1), radius) {
        cells.take(middle).forEach { Cell(it, radius, actions) }
        val open = home.notice == null
        if (open && !home.canSealAll) {
            HexStone(radius, Sea.DarkStone) {
                Label("ALL\nSEALED", display(28, Sea.Stone), align = TextAlign.Center)
            }
        } else if (open) {
            HexStone(radius, Sea.Lime, Modifier.sealStone(HexShape, actions)) {
                Label("SEAL\nALL", display(34, Sea.Dark), align = TextAlign.Center)
            }
        } else {
            // Only says what is going on: it is not a button.
            HexStone(radius, Sea.DarkStone) {
                Label("EMERGENCY\nTIME", display(22, Sea.Stone), align = TextAlign.Center)
            }
        }
        cells.drop(middle).forEach { Cell(it, radius, actions) }
    }
}

@Composable
private fun Cell(app: AppStone?, radius: Dp, actions: HomeActions) {
    if (app == null) {
        HexStone(
            radius, Color.Transparent,
            Modifier.testTag("btnAddApp").clip(HexShape)
                .clickable(role = Role.Button, onClick = actions.addApp)
                .drawBehind {
                    val dash = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()))
                    drawPath(
                        hexPath(size, 2.dp.toPx()), Sea.Dark,
                        style = Stroke(2.dp.toPx(), pathEffect = dash)
                    )
                }
        ) { Label("Add app", body(16, weight = FontWeight.Bold)) }
        return
    }
    val color = if (app.sealed) Sea.Lime else Sea.Dark
    HexStone(
        radius, if (app.sealed) Sea.Dark else Sea.Light,
        Modifier.testTag("stone:${app.packageName}").clip(HexShape)
            .clickable(onClickLabel = "Open its page", role = Role.Button) { actions.openApp(app.packageName) },
        edge = if (app.sealed) 0f else app.used
    ) {
        Column(Modifier.padding(horizontal = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            FitText(
                app.name, body(15, color, FontWeight.Bold), align = TextAlign.Center,
                maxLines = 2, smallest = 0.7f
            )
            FitText(app.note, body(15, color), align = TextAlign.Center, smallest = 0.6f)
        }
    }
}

/** With very large text, a plain list: names do not fit in stones. */
@Composable
private fun AppList(home: Home.Stones, actions: HomeActions) {
    if (home.notice == null && home.canSealAll) {
        BigButton("Seal all (hold)", Sea.Lime, Sea.Dark, {}, Modifier.sealStone(androidx.compose.ui.graphics.RectangleShape, actions))
        Spacer(Modifier.height(12.dp))
    }
    home.apps.forEach { app ->
        Card(
            Modifier.testTag("stone:${app.packageName}")
                .clickable(onClickLabel = "Open its page", role = Role.Button) { actions.openApp(app.packageName) }
        ) {
            Column(Modifier.weight(1f)) {
                FitText(app.name, body(18, weight = FontWeight.Bold))
                Label(app.note, body(16))
            }
        }
        Spacer(Modifier.height(6.dp))
    }
    BigButton("Add app", Sea.Stone, Sea.Dark, actions.addApp, Modifier.testTag("btnAddApp"), outline = Sea.Dark)
}

/** A long stone with pointed ends. */
private val Banner = GenericShape { size, _ ->
    val point = minOf(size.height / 4, size.width / 8)
    moveTo(point, 0f)
    lineTo(size.width - point, 0f)
    lineTo(size.width, size.height / 2)
    lineTo(size.width - point, size.height)
    lineTo(point, size.height)
    lineTo(0f, size.height / 2)
    close()
}

@Composable
private fun NightBanner(night: String?, onClick: () -> Unit) {
    val modifier = Modifier.fillMaxWidth().heightIn(min = 76.dp).clip(Banner).background(Sea.Dark)
        .clickable(onClickLabel = "Change Night seal", role = Role.Button, onClick = onClick)
        .testTag("btnNightBanner").padding(horizontal = 32.dp, vertical = 12.dp)
    val times: @Composable () -> Unit = {
        FitText(night?.uppercase() ?: "OFF", display(32, Sea.Lime, lineHeight = 1f))
    }
    if (largeText()) {
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
            Label("Night seal", body(17, Sea.Stone, FontWeight.Bold))
            times()
        }
    } else {
        Row(modifier, Arrangement.Center, Alignment.CenterVertically) {
            Label("Night seal", body(17, Sea.Stone, FontWeight.Bold))
            Spacer(Modifier.width(12.dp))
            times()
        }
    }
}

@Composable
private fun AllSealedScreen(home: Home.AllSealed, actions: HomeActions) = Screen(Sea.Dark) {
    Brand(Sea.Stone) {
        // Adding only makes a seal stricter, so it stays possible.
        Link("Add app", actions.addApp, Modifier.testTag("btnAddApp"), Sea.Stone)
        Link("Settings", actions.settings, Modifier.testTag("linkSettings"), Sea.Stone)
    }
    Headline("All sealed", 64, Sea.Stone, Modifier.padding(top = 12.dp))
    FitText("UNTIL ${home.until.uppercase()}", display(64, Sea.Lime), Modifier.testTag("tvSealedUntil"))
    Spacer(Modifier.height(32.dp))
    if (largeText()) {
        home.apps.forEach { (packageName, name) ->
            Link(name, { actions.openApp(packageName) }, Modifier.testTag("stone:$packageName"), Sea.Stone)
        }
    } else {
        Wall { radius ->
            val middle = minOf(3, home.apps.size)
            Honeycomb(rowsFor(home.apps.size + 1), radius) {
                home.apps.take(middle).forEach { SealedStone(it, radius, actions) }
                HexStone(radius, Sea.Lime) { Lock() }
                home.apps.drop(middle).forEach { SealedStone(it, radius, actions) }
            }
        }
    }
    Label(
        "${home.toGo} to go. " + if (home.timer) "" else "There is no stop button.", body(17, Sea.Stone),
        Modifier.fillMaxWidth().padding(top = 32.dp), TextAlign.Center
    )
    Spacer(Modifier.weight(1f))
    Spacer(Modifier.height(24.dp))
    Link("See your time for each app", actions.time, Modifier.testTag("linkTime"), Sea.Stone)
    if (home.timer) {
        BigButton("Change the timer", Sea.Lime, Sea.Dark, actions.timer, Modifier.testTag("linkTimer"))
        Spacer(Modifier.height(12.dp))
    }
    if (home.emergency) {
        BigButton("Emergency", Sea.DarkStone, Sea.Stone, actions.emergency, Modifier.testTag("btnEmergency"))
    }
}

@Composable
private fun SealedStone(app: Pair<String, String>, radius: Dp, actions: HomeActions) = HexStone(
    radius, Sea.DarkStone,
    Modifier.testTag("stone:${app.first}").clip(HexShape)
        .clickable(onClickLabel = "Open its page", role = Role.Button) { actions.openApp(app.first) }
) {
    FitText(
        app.second, body(16, Sea.Stone, FontWeight.Bold), box = Modifier.padding(horizontal = 8.dp),
        align = TextAlign.Center, maxLines = 2, smallest = 0.6f
    )
}

@Composable
internal fun Lock(height: Dp = 68.dp) {
    Canvas(Modifier.size(height * (50f / 68f), height).semantics { contentDescription = "Locked" }) {
        val w = size.width
        val h = size.height
        val bar = w * 0.16f
        drawArc(
            Sea.Dark, 180f, 180f, false, Offset(w * 0.18f, bar / 2),
            Size(w * 0.64f, h * 0.5f), style = Stroke(bar)
        )
        drawRect(Sea.Dark, Offset(w * 0.10f, h * 0.24f), Size(bar, h * 0.24f))
        drawRect(Sea.Dark, Offset(w * 0.90f - bar, h * 0.24f), Size(bar, h * 0.24f))
        drawRect(Sea.Dark, Offset(0f, h * 0.44f), Size(w, h * 0.56f))
    }
}
