package com.joseantony.seastone.ui

import com.joseantony.seastone.ui.theme.FitText
import android.os.Bundle
import android.os.CountDownTimer
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.joseantony.seastone.focus.FocusController
import com.joseantony.seastone.focus.FocusState
import com.joseantony.seastone.service.SeastoneAccessibilityService
import com.joseantony.seastone.ui.theme.BackLink
import com.joseantony.seastone.ui.theme.BigButton
import com.joseantony.seastone.ui.theme.HexStone
import com.joseantony.seastone.ui.theme.Headline
import com.joseantony.seastone.ui.theme.Label
import com.joseantony.seastone.ui.theme.Screen
import com.joseantony.seastone.ui.theme.Sea
import com.joseantony.seastone.ui.theme.body
import com.joseantony.seastone.ui.theme.display

/** Sealing the picked apps for a short time. */
class SessionActivity : AppCompatActivity() {

    private var countDownTimer: CountDownTimer? = null
    private val lockSetup = LockSetup(this)

    private var minutes by mutableStateOf(25)
    /** "25:00" while a timer runs, else null. */
    private var left by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            SessionScreen(
                left, minutes,
                onMinutes = { minutes = it.coerceIn(5, 180) },
                onStart = { length ->
                    minutes = length
                    lockSetup.beforeLock { startSession() }
                },
                onExtend = ::showExtendDialog,
                onStop = ::showStopConfirmation,
                onBack = ::finish
            )
        }
    }

    // The session lives in stored time stamps; the screen only mirrors it.
    override fun onStart() {
        super.onStart()
        render()
    }

    override fun onStop() {
        super.onStop()
        countDownTimer?.cancel()
    }

    private fun startSession() {
        if (!SeastoneAccessibilityService.isEnabled(this)) {
            Toast.makeText(this, "Switch on Seastone in Accessibility so apps can be sealed", Toast.LENGTH_LONG).show()
        }
        val state = FocusState.get(this)
        state.startSession(minutes)
        FocusController.refresh(this, state)
        render()
    }

    private fun render() {
        countDownTimer?.cancel()
        val state = FocusState.get(this)
        val end = state.sessionEndsAt()
        if (end == null) {
            left = null
            return
        }
        left = timerText(end - state.now())
        countDownTimer = object : CountDownTimer(end - state.now(), 1000) {
            override fun onTick(millisUntilFinished: Long) {
                left = timerText(millisUntilFinished)
            }

            override fun onFinish() {
                FocusController.refresh(this@SessionActivity)
                Toast.makeText(this@SessionActivity, "The seal is over", Toast.LENGTH_LONG).show()
                render()
            }
        }.start()
    }

    private fun timerText(millis: Long): String {
        val seconds = millis / 1000
        val hours = seconds / 3600
        val rest = "%02d:%02d".format(seconds / 60 % 60, seconds % 60)
        return if (hours > 0) "$hours:$rest" else rest
    }

    private fun showStopConfirmation() {
        AlertDialog.Builder(this)
            .setTitle("End the timer early?")
            .setMessage("Your apps will open again.")
            .setPositiveButton("End it") { _, _ -> endSession() }
            .setNegativeButton("Keep going", null)
            .show()
    }

    private fun endSession() {
        val state = FocusState.get(this)
        state.stopSession()
        FocusController.refresh(this, state)
        render()
    }

    private fun showExtendDialog() {
        val options = arrayOf("5 more minutes", "15 more minutes", "30 more minutes", "1 more hour")
        val values = arrayOf(5, 15, 30, 60)

        AlertDialog.Builder(this)
            .setTitle("Add time")
            .setItems(options) { _, which -> extendSession(values[which]) }
            .show()
    }

    private fun extendSession(minutes: Int) {
        val state = FocusState.get(this)
        state.extendSession(minutes)
        FocusController.refresh(this, state)
        render()
        Toast.makeText(this, "Time added", Toast.LENGTH_SHORT).show()
    }
}

@Composable
fun SessionScreen(
    left: String?,
    minutes: Int,
    onMinutes: (Int) -> Unit,
    onStart: (Int) -> Unit,
    onExtend: () -> Unit,
    onStop: () -> Unit,
    onBack: () -> Unit
) = Screen {
    BackLink("Home", onBack)
    if (left == null) {
        Headline("Seal for a short time", 52, modifier = Modifier.padding(top = 8.dp))
        Label("Your picked apps stay shut until the time is up.", body(17), Modifier.padding(top = 8.dp, bottom = 24.dp))
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) {
            for (quick in listOf(15, 25, 60)) {
                BigButton(
                    "$quick min", Sea.Light, Sea.Dark, { onStart(quick) },
                    Modifier.weight(1f).padding(horizontal = 4.dp).testTag("btnQuick$quick")
                )
            }
        }
        Spacer(Modifier.weight(1f))
        Label("Or choose", body(17, weight = FontWeight.Bold), Modifier.padding(top = 24.dp, bottom = 12.dp))
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            BigButton("\u22125", Sea.Light, Sea.Dark, { onMinutes(minutes - 5) }, Modifier.weight(1f))
            FitText(
                "$minutes\u00a0min", display(52, Sea.Dark), Modifier.testTag("tvSessionMinutes"),
                Modifier.weight(2f), TextAlign.Center
            )
            BigButton("+5", Sea.Light, Sea.Dark, { onMinutes(minutes + 5) }, Modifier.weight(1f))
        }
        Spacer(Modifier.height(24.dp))
        BigButton("Seal", Sea.Lime, Sea.Dark, { onStart(minutes) }, Modifier.testTag("btnStartSession"))
    } else {
        Headline("Sealed for", 52, modifier = Modifier.padding(top = 8.dp))
        Spacer(Modifier.height(32.dp))
        Row(Modifier.fillMaxWidth(), Arrangement.Center) {
            HexStone(150.dp, Sea.Dark) {
                FitText(left, display(if (left.length > 5) 56 else 76, Sea.Lime), Modifier.testTag("tvTimer"))
            }
        }
        Spacer(Modifier.weight(1f))
        Spacer(Modifier.height(24.dp))
        BigButton("Add time", Sea.Lime, Sea.Dark, onExtend, Modifier.testTag("btnExtendSession"))
        Spacer(Modifier.height(12.dp))
        BigButton("End early", Sea.Stone, Sea.Dark, onStop, Modifier.testTag("btnStopSession"), outline = Sea.Dark)
    }
}
