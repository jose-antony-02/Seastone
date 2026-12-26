package com.joseantony.seastone.ui

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.joseantony.seastone.focus.Blocker
import com.joseantony.seastone.focus.FocusState
import com.joseantony.seastone.focus.Limit
import com.joseantony.seastone.focus.Limits
import com.joseantony.seastone.focus.UsageHistory
import com.joseantony.seastone.focus.counted
import com.joseantony.seastone.service.SeastoneAccessibilityService
import com.joseantony.seastone.ui.theme.BackLink
import com.joseantony.seastone.ui.theme.BigButton
import com.joseantony.seastone.ui.theme.Card
import com.joseantony.seastone.ui.theme.CheckRow
import com.joseantony.seastone.ui.theme.HEX_WIDTH
import com.joseantony.seastone.ui.theme.HexStone
import com.joseantony.seastone.ui.theme.Headline
import com.joseantony.seastone.ui.theme.Label
import com.joseantony.seastone.ui.theme.Screen
import com.joseantony.seastone.ui.theme.Sea
import com.joseantony.seastone.ui.theme.body
import com.joseantony.seastone.ui.theme.display

/** What is typed on the limit screen. Empty text means no limit of that kind. */
data class LimitForm(val minutes: String = "", val opens: String = "", val pause: Boolean = false) {
    fun toLimit() = Limit(
        minutes.toIntOrNull()?.takeIf { it > 0 }, opens.toIntOrNull()?.takeIf { it > 0 }, pause
    )

    /** [by] more or less, where going down to nothing means no limit. */
    fun stepMinutes(by: Int) = copy(minutes = step(minutes, by))
    fun stepOpens(by: Int) = copy(opens = step(opens, by))

    private fun step(value: String, by: Int): String {
        val next = (value.toIntOrNull() ?: 0) + by
        return if (next <= 0) "" else next.coerceAtMost(9999).toString()
    }

    companion object {
        fun of(limit: Limit) = LimitForm(
            limit.minutes?.toString().orEmpty(), limit.opens?.toString().orEmpty(), limit.pause
        )
    }
}

/** The daily limit for one app. */
class LimitActivity : AppCompatActivity() {

    private val lockSetup = LockSetup(this)
    private lateinit var target: String
    private val limits get() = Limits.get(this)

    private var form by mutableStateOf(LimitForm())
    private var today by mutableStateOf<String?>(null)
    private var tomorrow by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val name = intent.getStringExtra(EXTRA_PACKAGE)
        if (name == null || !Blocker.canLimit(this, name)) {
            Toast.makeText(this, "This app is always open", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        target = name

        val current = limits.pendingFor(target)?.limit ?: limits.limitFor(target)
        // A new limit starts from a sensible number.
        form = current?.let { LimitForm.of(it) } ?: LimitForm(minutes = "30")
        render()
        val label = label()
        val average = averageText()
        setContent {
            LimitScreen(
                label, form, average, today, tomorrow,
                onChange = { form = it },
                onSave = ::save,
                onCancelChange = {
                    limits.cancelPending(target)
                    form = LimitForm.of(limits.limitFor(target) ?: Limit())
                    render()
                },
                onBack = ::finish
            )
        }
    }

    private fun averageText(): String {
        val average = UsageHistory.averageMinutes(this, target)
            ?: return "Allow Usage access in Settings to see how long you use it."
        return usageAdvice(average)
    }

    private fun save() {
        val wanted = form.toLimit()
        lockSetup.beforeLock {
            // Note how the clock stands before there is anything to win by moving it.
            FocusState.get(this).noteClock()
            limits.setLimit(target, wanted)
            val message = when {
                !SeastoneAccessibilityService.isEnabled(this) ->
                    "Saved. Switch on Seastone in Accessibility so limits work."
                limits.pendingFor(target) != null -> "Saved. The easier part starts tomorrow."
                else -> "Saved"
            }
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            render()
            intent.getStringArrayListExtra(EXTRA_QUEUE)?.let { next(this, it); finish() }
        }
    }

    private fun render() {
        val pending = limits.pendingFor(target)
        today = pending?.let { "Today: ${LimitText.of(limits.limitFor(target) ?: Limit())}" }
        tomorrow = pending?.let { "Starts tomorrow: ${LimitText.of(it.limit)}" }
    }

    private fun label(): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(target, 0)).toString()
    } catch (e: PackageManager.NameNotFoundException) {
        target
    }

    companion object {
        const val EXTRA_PACKAGE = "limit_package"
        /** The apps still waiting for a limit, when several were just picked. */
        const val EXTRA_QUEUE = "limit_queue"

        /** Asks for the next limit; after the last one, first setup chooses Emergency apps. */
        fun next(context: Context, queue: List<String>) {
            val first = queue.firstOrNull()
            if (first != null) {
                context.startActivity(
                    Intent(context, LimitActivity::class.java)
                        .putExtra(EXTRA_PACKAGE, first)
                        .putStringArrayListExtra(EXTRA_QUEUE, ArrayList(queue.drop(1)))
                )
            } else if (!Limits.get(context).setupFinished) {
                context.startActivity(Intent(context, EmergencyAppsActivity::class.java))
            }
        }
    }
}

/** The shortest limit the minus and plus buttons give. */
private const val SMALLEST_LIMIT_MINUTES = 5

/** What the limit screen says about [minutes] a day of use now. */
internal fun usageAdvice(minutes: Long): String {
    val use = if (minutes < 1) "less than 1 minute" else "about ${counted(minutes, "minute")}"
    // Advising a lower limit only helps when there is room below.
    val advice = if (minutes > SMALLEST_LIMIT_MINUTES) " A limit well below that works best." else ""
    return "You use it $use a day now.$advice"
}

@Composable
fun LimitScreen(
    app: String,
    form: LimitForm,
    average: String,
    today: String?,
    tomorrow: String?,
    onChange: (LimitForm) -> Unit,
    onSave: () -> Unit,
    onCancelChange: () -> Unit,
    onBack: () -> Unit
) = Screen {
    BackLink(app, onBack)
    Headline("Minutes a day", 48, modifier = Modifier.padding(top = 8.dp))
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 16.dp), contentAlignment = Alignment.Center) {
        val radius = min((maxWidth - 128.dp) / HEX_WIDTH, 122.dp)
        Row(
            Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically
        ) {
            Step("\u22125", "5 minutes less", 56.dp) { onChange(form.stepMinutes(-5)) }
            HexStone(radius, Sea.Dark) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Number(
                        form.minutes, "No", "Minutes a day", (radius.value * 1.04f).toInt(), Sea.Lime,
                        radius * HEX_WIDTH, "etLimitMinutes"
                    ) { onChange(form.copy(minutes = it)) }
                    Label(
                        if (form.minutes.isEmpty()) "time limit" else "minutes",
                        body(18, Sea.Stone, FontWeight.SemiBold)
                    )
                }
            }
            Step("+5", "5 minutes more", 56.dp) { onChange(form.stepMinutes(5)) }
        }
    }
    Label(average, body(18, weight = FontWeight.Medium), Modifier.fillMaxWidth().padding(top = 16.dp), TextAlign.Center)
    Spacer(Modifier.weight(1f))
    Spacer(Modifier.height(20.dp))
    Card {
        Label("Times you can open it", body(18, weight = FontWeight.Bold), Modifier.weight(1f))
        Step("\u2212", "One opening less", 48.dp) { onChange(form.stepOpens(-1)) }
        Number(form.opens, "Any", "Times you can open it", 34, Sea.Dark, 56.dp, "etLimitOpens") {
            onChange(form.copy(opens = it))
        }
        Step("+", "One opening more", 48.dp) { onChange(form.stepOpens(1)) }
    }
    Spacer(Modifier.height(6.dp))
    CheckRow(
        "Pause first", "A 10 second wait before it opens", form.pause,
        { onChange(form.copy(pause = it)) }, Modifier.testTag("switchLimitPause"), role = Role.Switch
    )
    Spacer(Modifier.height(20.dp))
    BigButton("Save", Sea.Lime, Sea.Dark, onSave, Modifier.testTag("btnLimitSave"))
    if (tomorrow != null) {
        today?.let { Label(it, body(16), Modifier.padding(top = 16.dp)) }
        Label(tomorrow, body(16, weight = FontWeight.Bold), Modifier.padding(vertical = 4.dp).testTag("tvLimitPending"))
        BigButton(
            "Cancel the change for tomorrow", Sea.Stone, Sea.Dark, onCancelChange,
            Modifier.testTag("btnLimitCancel"), outline = Sea.Dark
        )
    }
    Label(
        "You can lower it any time. Raising it starts tomorrow.", body(15),
        Modifier.fillMaxWidth().padding(top = 12.dp), TextAlign.Center
    )
}

/** A number that can be typed, or changed with the buttons beside it. */
@Composable
private fun Number(
    value: String,
    empty: String,
    description: String,
    size: Int,
    color: androidx.compose.ui.graphics.Color,
    width: Dp,
    tag: String,
    onChange: (String) -> Unit
) {
    BasicTextField(
        value = value,
        onValueChange = { typed -> onChange(typed.filter { it.isDigit() }.take(4)) },
        modifier = Modifier.width(width).testTag(tag).semantics { contentDescription = description },
        textStyle = display(size, color, lineHeight = 1.05f).copy(textAlign = TextAlign.Center),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
        cursorBrush = SolidColor(color),
        decorationBox = { field ->
            Box(contentAlignment = Alignment.Center) {
                if (value.isEmpty()) Label(empty.uppercase(), display(size, color, lineHeight = 1.05f))
                field()
            }
        }
    )
}

@Composable
private fun Step(text: String, description: String, size: Dp, onClick: () -> Unit) {
    Box(
        Modifier.size(size).background(if (size > 48.dp) Sea.Light else Sea.Stone)
            .clickable(onClickLabel = description, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) { Label(text, body(20, weight = FontWeight.Bold)) }
}
