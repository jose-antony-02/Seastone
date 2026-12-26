package com.joseantony.seastone.ui

import com.joseantony.seastone.ui.theme.FitText
import android.app.TimePickerDialog
import android.os.Bundle
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.joseantony.seastone.focus.Blocker
import com.joseantony.seastone.focus.FocusController
import com.joseantony.seastone.focus.Limits
import com.joseantony.seastone.focus.Seals
import com.joseantony.seastone.focus.SetTimes
import com.joseantony.seastone.service.SeastoneAccessibilityService
import com.joseantony.seastone.ui.theme.BackLink
import com.joseantony.seastone.ui.theme.BigButton
import com.joseantony.seastone.ui.theme.HEX_WIDTH
import com.joseantony.seastone.ui.theme.HexShape
import com.joseantony.seastone.ui.theme.HexStone
import com.joseantony.seastone.ui.theme.Headline
import com.joseantony.seastone.ui.theme.Label
import com.joseantony.seastone.ui.theme.Screen
import com.joseantony.seastone.ui.theme.Sea
import com.joseantony.seastone.ui.theme.body
import com.joseantony.seastone.ui.theme.display
import com.joseantony.seastone.ui.theme.largeText
import java.time.DayOfWeek

/** What is picked on the set times page. */
data class TimesForm(
    val from: Int = 9 * 60,
    val to: Int = 18 * 60,
    val days: Set<DayOfWeek> = setOf(
        DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY
    )
) {
    val valid: Boolean get() = SetTimes.isValid(from, to, days)
}

/** "Sealed at set times" for one app. Nothing changes until Save. */
class SetTimesActivity : AppCompatActivity() {

    private val lockSetup = LockSetup(this)
    private var form by mutableStateOf(TimesForm())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val target = intent.getStringExtra(AppActivity.EXTRA_PACKAGE)
        if (target == null || !Blocker.canLimit(this, target)) {
            finish()
            return
        }
        Seals.get(this).plan(target).times?.let { form = TimesForm(it.from, it.to, it.days) }
        val name = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(target, 0)).toString()
        } catch (e: android.content.pm.PackageManager.NameNotFoundException) {
            target
        }
        setContent {
            SetTimesScreen(
                name, form,
                onFrom = { pick("From", form.from) { form = form.copy(from = it) } },
                onTo = { pick("To", form.to) { form = form.copy(to = it) } },
                onDay = { day ->
                    form = form.copy(days = if (day in form.days) form.days - day else form.days + day)
                },
                onSave = { save(target) },
                onBack = ::finish
            )
        }
    }

    private fun save(target: String) {
        if (!form.valid) return
        val times = SetTimes(form.from, form.to, form.days)
        lockSetup.beforeLock {
            FocusController.change(this) {
                it.setTimes(target, times)
                if (!intent.getBooleanExtra(AppActivity.EXTRA_SETTING_UP, false)) Limits.get(this).finishSetup()
            }
            if (!SeastoneAccessibilityService.isEnabled(this)) {
                Toast.makeText(this, AppActivity.NEEDS_ACCESSIBILITY, Toast.LENGTH_LONG).show()
            }
            finish()
        }
    }

    private fun pick(title: String, current: Int, onPicked: (Int) -> Unit) {
        TimePickerDialog(
            this, { _, hour, minute -> onPicked(hour * 60 + minute) },
            current / 60, current % 60, DateFormat.is24HourFormat(this)
        ).apply { setTitle(title) }.show()
    }
}

@Composable
fun SetTimesScreen(
    app: String,
    form: TimesForm,
    onFrom: () -> Unit,
    onTo: () -> Unit,
    onDay: (DayOfWeek) -> Unit,
    onSave: () -> Unit,
    onBack: () -> Unit
) = Screen {
    BackLink(app, onBack)
    Headline("Set times", 56, modifier = Modifier.padding(top = 12.dp))
    TimeBoxes("From", form.from, onFrom, "To", form.to, onTo)
    Label("On these days", body(16, weight = FontWeight.Bold), Modifier.padding(top = 32.dp, bottom = 16.dp))
    Days(form.days, onDay)
    Label(
        SealText.promise(LocalContext.current, form.from, form.to, form.days), body(17),
        Modifier.padding(top = 24.dp).testTag("tvTimesPromise")
    )
    Spacer(Modifier.weight(1f))
    Spacer(Modifier.height(24.dp))
    BigButton(
        "Save", if (form.valid) Sea.Lime else Sea.Light, if (form.valid) Sea.Dark else Sea.Line,
        onSave, Modifier.testTag("btnTimesSave"), form.valid
    )
    Label(
        "More sealing starts now. Less sealing starts tomorrow.", body(15),
        Modifier.fillMaxWidth().padding(top = 12.dp), TextAlign.Center
    )
}

/** Two big times side by side, each a button. */
@Composable
fun TimeBoxes(
    first: String, firstMinute: Int, onFirst: () -> Unit,
    second: String, secondMinute: Int, onSecond: () -> Unit,
    enabled: Boolean = true
) {
    val large = largeText()
    val box: @Composable (String, Int, () -> Unit, Modifier) -> Unit = { title, minute, onClick, modifier ->
        TimeBox(title, minute, onClick, enabled, modifier)
    }
    if (large) {
        Column(Modifier.padding(top = 24.dp)) {
            box(first, firstMinute, onFirst, Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            box(second, secondMinute, onSecond, Modifier.fillMaxWidth())
        }
    } else {
        Row(Modifier.fillMaxWidth().padding(top = 24.dp), Arrangement.spacedBy(10.dp)) {
            box(first, firstMinute, onFirst, Modifier.weight(1f))
            box(second, secondMinute, onSecond, Modifier.weight(1f))
        }
    }
    Label(
        "Tap a time to change it.", body(16),
        Modifier.fillMaxWidth().padding(top = 14.dp), TextAlign.Center
    )
}

@Composable
private fun TimeBox(title: String, minute: Int, onClick: () -> Unit, enabled: Boolean, modifier: Modifier) {
    val context = LocalContext.current
    val twelve = !DateFormat.is24HourFormat(context)
    val hour = if (twelve) (minute / 60 + 11) % 12 + 1 else minute / 60
    val time = "$hour:${(minute % 60).toString().padStart(2, '0')}"
    val half = if (!twelve) "" else if (minute < 12 * 60) "AM" else "PM"
    Column(
        modifier.background(if (enabled) Sea.Dark else Sea.DarkStone)
            .clickable(enabled = enabled, onClickLabel = "Change", role = Role.Button, onClick = onClick)
            .testTag("time:$title").heightIn(min = 150.dp).padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Label(title, body(16, Sea.Stone, FontWeight.Bold))
        FitText(time, display(64, Sea.Lime, lineHeight = 1.1f))
        Label(half, body(16, Sea.Stone, FontWeight.Bold))
    }
}

/** A stone for each day of the week, Monday first. */
@Composable
private fun Days(chosen: Set<DayOfWeek>, onDay: (DayOfWeek) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val radius = min((maxWidth - 24.dp) / 7 / HEX_WIDTH, 26.dp)
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            DayOfWeek.values().forEach { day ->
                val on = day in chosen
                HexStone(
                    radius, if (on) Sea.Dark else Sea.Stone,
                    Modifier.clip(HexShape)
                        .toggleable(on, role = Role.Checkbox) { onDay(day) }
                        .testTag("day:${day.name}")
                        .semantics { contentDescription = SealText.dayName(day) },
                    outline = if (on) null else Sea.Dark
                ) {
                    Label(
                        day.name.take(1), body(15, if (on) Sea.Lime else Sea.Dark, FontWeight.Bold),
                        Modifier.clearAndSetSemantics { }
                    )
                }
            }
        }
    }
}
