package com.joseantony.seastone.ui

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.fillMaxWidth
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
import com.joseantony.seastone.focus.FocusController
import com.joseantony.seastone.focus.FocusState
import com.joseantony.seastone.ui.theme.BackLink
import com.joseantony.seastone.ui.theme.BigButton
import com.joseantony.seastone.ui.theme.Card
import com.joseantony.seastone.ui.theme.HexStone
import com.joseantony.seastone.ui.theme.Headline
import com.joseantony.seastone.ui.theme.Label
import com.joseantony.seastone.ui.theme.Screen
import com.joseantony.seastone.ui.theme.Sea
import com.joseantony.seastone.ui.theme.body
import java.time.Instant
import java.time.ZoneId

data class NightState(
    val on: Boolean,
    /** "Starts tonight at 10 PM" and so on. */
    val status: String,
    val sleep: Int,
    val wake: Int,
    /** Night seal is running, so nothing here can change. */
    val fixed: Boolean
)

class NightActions(
    val toggle: () -> Unit = {},
    val sleep: () -> Unit = {},
    val wake: () -> Unit = {},
    val test: () -> Unit = {},
    val back: () -> Unit = {}
)

/** Night seal: the switch, the two times and a trial. */
class NightSealActivity : AppCompatActivity() {

    private val lockSetup = LockSetup(this)
    private val controls = ScheduleControls(this, lockSetup) {
        FocusController.refresh(this)
        render()
    }
    private val handler = Handler(Looper.getMainLooper())
    private var shown by mutableStateOf<NightState?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val actions = NightActions(
            toggle = { controls.toggleNightLock() },
            sleep = { controls.pickSleep() },
            wake = { controls.pickWake() },
            test = { controls.testNightLock() },
            back = ::finish
        )
        setContent { shown?.let { NightSealScreen(it, actions) } }
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacksAndMessages(null)
    }

    private fun render() {
        val state = FocusState.get(this)
        shown = NightState(
            state.nightEnabled, controls.nightStatus(), state.nightStartMinute, state.nightEndMinute,
            state.nightEndsAt() != null
        )
        handler.removeCallbacksAndMessages(null)
        state.nextChangeAt()?.let {
            handler.postDelayed(::render, (it - state.now()).coerceAtLeast(0) + 500)
        }
    }

    companion object {
        /** When Night seal next starts, in words. */
        fun startsAt(time: String, start: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
            val from = Instant.ofEpochMilli(start).atZone(zone)
            val day = when {
                from.toLocalDate() != Instant.ofEpochMilli(now).atZone(zone).toLocalDate() -> "tomorrow"
                from.hour >= 18 -> "tonight"
                else -> "today"
            }
            return "Starts $day at $time"
        }
    }
}

@Composable
fun NightSealScreen(state: NightState, actions: NightActions) = Screen {
    BackLink("Home", actions.back)
    Headline("Night seal", 56, modifier = Modifier.padding(top = 12.dp))
    Label(
        "Your whole phone sleeps, every night. Calls and alarms still work.", body(17),
        Modifier.padding(top = 4.dp, bottom = 16.dp)
    )
    Card(
        Modifier.toggleable(state.on, enabled = !state.fixed, role = Role.Switch) { actions.toggle() }
            .testTag("btnNightToggle")
    ) {
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Label(if (state.on) "On" else "Off", body(19, weight = FontWeight.Bold))
            Label(state.status, body(15), Modifier.testTag("tvNightStatus"))
        }
        Switch(state.on)
    }
    TimeBoxes("Sleep", state.sleep, actions.sleep, "Wake", state.wake, actions.wake, !state.fixed)
    Spacer(Modifier.weight(1f))
    Spacer(Modifier.height(24.dp))
    BigButton(
        "Try it for 5 minutes", Sea.Stone, if (state.fixed) Sea.Line else Sea.Dark, actions.test,
        Modifier.testTag("btnNightTest"), !state.fixed, outline = if (state.fixed) Sea.Line else Sea.Dark
    )
    Label(
        "While Night seal is running, nothing here can be changed.", body(15),
        Modifier.fillMaxWidth().padding(top = 12.dp), TextAlign.Center
    )
}

/** A small track with a stone at the end it is switched to. */
@Composable
private fun Switch(on: Boolean) {
    Box(
        Modifier.size(64.dp, 34.dp).background(if (on) Sea.Dark else Sea.Stone).padding(horizontal = 4.dp)
            .clearAndSetSemantics { },
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart
    ) { HexStone(13.dp, if (on) Sea.Lime else Sea.Line) }
}
