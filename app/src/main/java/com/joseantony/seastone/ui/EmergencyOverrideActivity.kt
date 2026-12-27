package com.joseantony.seastone.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.CountDownTimer
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.joseantony.seastone.NightLockActivity
import com.joseantony.seastone.data.AppDatabase
import com.joseantony.seastone.focus.Blocker
import com.joseantony.seastone.focus.FocusController
import com.joseantony.seastone.focus.FocusState
import com.joseantony.seastone.focus.Limits
import com.joseantony.seastone.focus.NightScreens
import com.joseantony.seastone.focus.counted
import com.joseantony.seastone.ui.theme.BigButton
import com.joseantony.seastone.ui.theme.HexStone
import com.joseantony.seastone.ui.theme.Honeycomb
import com.joseantony.seastone.ui.theme.Label
import com.joseantony.seastone.ui.theme.Screen
import com.joseantony.seastone.ui.theme.Sea
import com.joseantony.seastone.ui.theme.body
import com.joseantony.seastone.ui.theme.display
import com.joseantony.seastone.ui.theme.largeText

/** What the emergency screen says will happen. */
data class EmergencyPlan(
    /** Names of the apps that will open. */
    val opens: List<String>,
    /** Names of some apps that stay sealed. */
    val stays: List<String>,
    val usesLeft: Int,
    /** Night seal is on, so much more than [stays] is shut. */
    val everything: Boolean = false
) {
    val somethingToOpen: Boolean get() = opens.isNotEmpty() && usesLeft > 0
}

class EmergencyOverrideActivity : AppCompatActivity() {

    private lateinit var database: AppDatabase

    private var waitTimer: CountDownTimer? = null
    private var secondsLeft by mutableStateOf(WAIT_SECONDS)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        database = AppDatabase.getInstance(this)
        val plan = plan()
        setContent {
            EmergencyScreen(plan, secondsLeft, { finish() }, ::openDialer) {
                if (secondsLeft <= 0 && plan.somethingToOpen) performEmergencyOverride()
            }
        }

        // Back does nothing: wait, or choose Cancel.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = Unit
        })

        if (plan.somethingToOpen) {
            // The 60 second wait is longer than many screen timeouts.
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            startWaitTimer()
        }
    }

    private fun plan(): EmergencyPlan {
        val limits = Limits.get(this)
        val emergency = limits.emergencyApps()
        // Night seal shuts everything; otherwise name only what is shut now.
        val state = FocusState.get(this)
        val night = state.nightEndsAt() != null
        val sealed = (Blocker.yourApps(this) - emergency).filter {
            night || Blocker.mustBlock(this, state, it) || Blocker.canLimit(this, it) && limits.sealOf(it) != null
        }.toSet()
        return EmergencyPlan(names(emergency), names(sealed), limits.emergencyUsesLeft(), night)
    }

    /** The names of the apps that are still installed. */
    private fun names(apps: Set<String>): List<String> = apps.mapNotNull { name ->
        try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(name, 0)).toString()
        } catch (e: PackageManager.NameNotFoundException) {
            null
        }
    }.sorted()

    override fun onStart() {
        super.onStart()
        NightScreens.visible++
    }

    override fun onStop() {
        super.onStop()
        NightScreens.visible--
    }

    private fun startWaitTimer() {
        waitTimer = object : CountDownTimer(WAIT_SECONDS * 1000L, 1000) {
            override fun onTick(millisUntilFinished: Long) {
                secondsLeft = ((millisUntilFinished + 999) / 1000).toInt()
            }

            override fun onFinish() {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                secondsLeft = 0
            }
        }.start()
    }

    private fun openDialer() {
        try {
            startActivity(Intent(Intent.ACTION_DIAL))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "No phone app found", Toast.LENGTH_LONG).show()
        }
    }

    private fun performEmergencyOverride() {
        // Opens the Emergency apps only; it ends by itself.
        val state = FocusState.get(this)
        val started = state.startOverride()
        FocusController.refresh(this, state)

        // Record this as an override
        if (started) {
            database.getDailyStats().apply {
                emergencyOverrides++
                database.saveDailyStats(this)
            }
        }

        val message = if (started) "Emergency apps are open for 30 minutes" else "Nothing to open right now"
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        // At night the apps are opened from the night screen, whatever was underneath.
        if (started && state.nightEndsAt() != null) {
            startActivity(
                Intent(this, NightLockActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            )
        }
        finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        waitTimer?.cancel()
    }

    private companion object {
        const val WAIT_SECONDS = 60
    }
}

@Composable
fun EmergencyScreen(
    plan: EmergencyPlan,
    secondsLeft: Int,
    onCancel: () -> Unit,
    onCall: () -> Unit,
    onOpen: () -> Unit
) = Screen(Sea.Dark) {
    val waiting = plan.somethingToOpen && secondsLeft > 0
    val ready = plan.somethingToOpen && secondsLeft <= 0
    Spacer(Modifier.height(24.dp))
    when {
        waiting -> {
            Label("EMERGENCY OPENS IN", display(30, Sea.Stone, lineHeight = 1f))
            Label("$secondsLeft", display(190, Sea.Lime, lineHeight = 1f), Modifier.testTag("tvEmergencyCount"))
            Label("${if (secondsLeft == 1) "second" else "seconds"}. Take a breath. Is it a real emergency?", body(18, Sea.Stone))
        }
        ready -> {
            Label("THE WAIT IS OVER", display(48, Sea.Stone, lineHeight = 1f))
            Label("Do you still need it?", body(18, Sea.Stone), Modifier.padding(top = 12.dp))
        }
        else -> {
            Label("NOTHING TO OPEN", display(48, Sea.Stone, lineHeight = 1f))
            val why = if (plan.usesLeft <= 0) "No uses left today." else "Your Emergency apps list is empty."
            Label("$why Calls still work.", body(18, Sea.Stone), Modifier.padding(top = 12.dp))
        }
    }
    if (plan.somethingToOpen) {
        Label(
            "These will open for 30 minutes", body(18, Sea.Stone, FontWeight.Bold),
            Modifier.padding(top = 32.dp, bottom = 20.dp)
        )
        if (largeText()) {
            plan.opens.forEach { Label(it, body(18, Sea.Lime, FontWeight.Bold)) }
        } else {
            Honeycomb(plan.opens.chunked(3).map { it.size }, 56.dp) {
                plan.opens.forEach { name ->
                    HexStone(56.dp, Sea.Lime) {
                        Label(
                            name, body(16, Sea.Dark, FontWeight.Bold),
                            Modifier.padding(horizontal = 4.dp), TextAlign.Center
                        )
                    }
                }
            }
        }
        val named = plan.stays.take(3).joinToString(", ")
        val more = plan.stays.size - 3
        val stays = when {
            plan.everything -> if (named.isEmpty()) "Everything else" else "$named and everything else"
            more > 0 -> "$named and $more more"
            else -> named
        }
        if (stays.isNotEmpty()) {
            Label("Stays sealed: $stays.", body(17, Sea.Stone), Modifier.padding(top = 24.dp))
        }
        Label(
            "You have ${counted(plan.usesLeft, "emergency use")} left today.",
            body(17, Sea.Stone), Modifier.padding(top = 16.dp)
        )
    }
    Spacer(Modifier.weight(1f))
    Spacer(Modifier.height(24.dp))
    if (ready) {
        BigButton("Open the apps", Sea.Lime, Sea.Dark, onOpen, Modifier.testTag("btnConfirmOverride"))
        Spacer(Modifier.height(12.dp))
    }
    BigButton(
        "I can wait. Cancel", if (ready) Sea.Dark else Sea.Lime, if (ready) Sea.Stone else Sea.Dark,
        onCancel, Modifier.fillMaxWidth().testTag("btnCancel"), outline = if (ready) Sea.Line else null
    )
    Spacer(Modifier.height(12.dp))
    BigButton("Call someone", Sea.DarkStone, Sea.Stone, onCall, Modifier.testTag("btnCall"))
}
