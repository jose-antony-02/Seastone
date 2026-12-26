package com.joseantony.seastone.ui

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.CountDownTimer
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.joseantony.seastone.data.AppDatabase
import com.joseantony.seastone.focus.Limits
import com.joseantony.seastone.focus.counted
import com.joseantony.seastone.ui.theme.BigButton
import com.joseantony.seastone.ui.theme.HEX_WIDTH
import com.joseantony.seastone.ui.theme.Headline
import com.joseantony.seastone.ui.theme.Label
import com.joseantony.seastone.ui.theme.Screen
import com.joseantony.seastone.ui.theme.Sea
import com.joseantony.seastone.ui.theme.body
import com.joseantony.seastone.ui.theme.display
import com.joseantony.seastone.ui.theme.drawPart
import com.joseantony.seastone.ui.theme.hexPath

/** Ten quiet seconds before an app set to "Pause first" opens. */
class PauseActivity : AppCompatActivity() {

    private var timer: CountDownTimer? = null
    private var secondsLeft by mutableStateOf((WAIT_MILLIS / 1000).toInt())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val target = intent.getStringExtra(EXTRA_PACKAGE)
        if (target == null) {
            finish()
            return
        }

        val limits = Limits.get(this)
        val usage = limits.usage(target)
        val limit = limits.limitFor(target)
        val facts = mutableListOf("You opened it ${counted(usage.opens, "time")} today.")
        limit?.opens?.let {
            facts.add("${counted((it - usage.opens).coerceAtLeast(0), "opening")} left.")
        }
        limits.minutesLeft(target)?.let { facts.add("${counted(it, "minute")} left.") }
        val name = label(target)
        setContent {
            PauseScreen(name, facts.joinToString(" "), secondsLeft, { neverMind() }, { openApp(target) })
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = goHome()
        })

        timer = object : CountDownTimer(WAIT_MILLIS, 1000) {
            override fun onTick(millisUntilFinished: Long) {
                secondsLeft = ((millisUntilFinished + 999) / 1000).toInt()
            }

            override fun onFinish() {
                secondsLeft = 0
            }
        }.start()
    }

    private fun neverMind() {
        AppDatabase.getInstance(this).recordNeverMind()
        goHome()
    }

    private fun openApp(target: String) {
        Limits.get(this).passPause(target)
        packageManager.getLaunchIntentForPackage(target)?.let { startActivity(it) }
        finish()
    }

    private fun goHome() {
        startActivity(
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        finish()
    }

    /** Leaving by any other way means the pause starts again next time. */
    override fun onStop() {
        super.onStop()
        finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        timer?.cancel()
    }

    private fun label(packageName: String): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(packageName, 0)).toString()
    } catch (e: PackageManager.NameNotFoundException) {
        "this app"
    }

    companion object {
        const val EXTRA_PACKAGE = "paused_package"
        const val WAIT_MILLIS = 10_000L
    }
}

@Composable
fun PauseScreen(
    name: String,
    facts: String,
    secondsLeft: Int,
    onNeverMind: () -> Unit,
    onOpen: () -> Unit
) = Screen(Sea.Dark) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 32.dp), contentAlignment = Alignment.Center) {
        val radius = min(maxWidth / HEX_WIDTH, 168.dp)
        val left = secondsLeft / (PauseActivity.WAIT_MILLIS / 1000f)
        Box(
            Modifier.size(radius * HEX_WIDTH, radius * 2).drawBehind {
                drawPath(hexPath(size), Sea.Raised)
                drawPart(hexPath(size, 10.dp.toPx()), left, Sea.Lime, 14.dp.toPx())
            }.clearAndSetSemantics { },
            contentAlignment = Alignment.Center
        ) {
            if (secondsLeft > 0) Label("$secondsLeft", display(170, Sea.Lime, lineHeight = 1f))
        }
    }
    Spacer(Modifier.height(32.dp))
    Headline("Do you need $name now?", 48, Sea.Stone)
    Label(facts, body(18, Sea.Stone), Modifier.padding(top = 16.dp))
    Spacer(Modifier.weight(1f))
    Spacer(Modifier.height(24.dp))
    BigButton("Never mind", Sea.Lime, Sea.Dark, onNeverMind, Modifier.testTag("btnPauseNeverMind"))
    Spacer(Modifier.height(16.dp))
    BigButton(
        if (secondsLeft > 0) "Open in ${counted(secondsLeft, "second")}" else "Open",
        Sea.Dark, Sea.Stone, onOpen, Modifier.testTag("btnPauseOpen"),
        enabled = secondsLeft <= 0, outline = if (secondsLeft > 0) Sea.Line else Sea.Stone
    )
}
