package com.joseantony.seastone

import com.joseantony.seastone.ui.theme.FitText
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.joseantony.seastone.focus.DeviceSignals
import com.joseantony.seastone.focus.FocusState
import com.joseantony.seastone.focus.Limits
import com.joseantony.seastone.ui.NightEmergency
import com.joseantony.seastone.ui.NightEmergencyScreen
import com.joseantony.seastone.focus.NightGuard
import com.joseantony.seastone.focus.NightScreens
import com.joseantony.seastone.service.SeastoneAccessibilityService
import com.joseantony.seastone.ui.EmergencyOverrideActivity
import com.joseantony.seastone.ui.Times
import com.joseantony.seastone.ui.theme.BigButton
import com.joseantony.seastone.ui.theme.HEX_WIDTH
import com.joseantony.seastone.ui.theme.HexShape
import com.joseantony.seastone.ui.theme.HexStone
import com.joseantony.seastone.ui.theme.Honeycomb
import com.joseantony.seastone.ui.theme.Label
import com.joseantony.seastone.ui.theme.Screen
import com.joseantony.seastone.ui.theme.Sea
import com.joseantony.seastone.ui.theme.body
import com.joseantony.seastone.ui.theme.display
import com.joseantony.seastone.ui.theme.hexPath
import com.joseantony.seastone.ui.theme.largeText

/**
 * What the phone shows during Night seal: the phone app, emergency access and
 * locking. It locks the phone by itself when left alone. While emergency access
 * runs it stays, showing the Emergency apps, and does not lock.
 */
class NightLockActivity : AppCompatActivity() {

    private val handler = Handler(Looper.getMainLooper())

    private var until by mutableStateOf("")
    private var toGo by mutableStateOf("")
    private var emergency by mutableStateOf<NightEmergency?>(null)

    private val refresh = object : Runnable {
        override fun run() {
            val showing = NightGuard.shared.failOpen(SystemClock.elapsedRealtime(), {
                Log.e("NightLockActivity", "Night Lock suspended after an error", it)
                finish()
            }) { render() }
            if (showing) handler.postDelayed(this, 1000)
        }
    }

    private val idle = object : Runnable {
        override fun run() {
            val busy = DeviceSignals.callInProgress(this@NightLockActivity) ||
                DeviceSignals.alarmRinging(this@NightLockActivity)
            if (!busy && NightGuard.shared.tryLock(SystemClock.elapsedRealtime())) {
                SeastoneAccessibilityService.lockPhone(this@NightLockActivity)
            }
            handler.postDelayed(this, IDLE_MILLIS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val open = emergency
            if (open != null) {
                NightEmergencyScreen(open, ::openApp, ::openDialer)
            } else {
                NightScreen(until, toGo, ::openDialer, {
                    startActivity(Intent(this, EmergencyOverrideActivity::class.java))
                }) { SeastoneAccessibilityService.lockPhone(this) }
            }
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = Unit // Back leads nowhere at night.
        })
    }

    override fun onStart() {
        super.onStart()
        NightScreens.visible++
        NightScreens.shown++
        NightGuard.shared.screenShown()
    }

    override fun onResume() {
        super.onResume()
        // The Emergency apps may have changed while this was away.
        emergency = null
        // At once, so that the page never shows the wrong one for a moment.
        refresh.run()
        restartIdleTimer()
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacksAndMessages(null)
    }

    override fun onStop() {
        super.onStop()
        NightScreens.visible--
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        restartIdleTimer()
    }

    private fun restartIdleTimer() {
        handler.removeCallbacks(idle)
        // The Emergency page is for reading and choosing: it does not lock.
        if (FocusState.get(this).overrideEndsAt() == null) handler.postDelayed(idle, IDLE_MILLIS)
    }

    /** False once Night seal is over or paused, and the screen is closing. */
    private fun render(): Boolean {
        val state = FocusState.get(this)
        val end = state.nightEndsAt()
        if (end == null) {
            finish()
            return false
        }
        until = Times.clock(this, end)
        toGo = "${Times.duration(end - state.now())} to go"
        val override = state.overrideEndsAt()
        if (override != null) {
            if (emergency == null) handler.removeCallbacks(idle)
            emergency = NightEmergency(
                Times.clock(this, override), Times.duration(override - state.now()),
                emergency?.apps ?: emergencyApps()
            )
        } else if (emergency != null) {
            emergency = null
            restartIdleTimer()
        }
        return true
    }

    /** The Emergency apps that are installed and can be opened, by name. */
    private fun emergencyApps(): List<Pair<String, String>> = Limits.get(this).emergencyApps()
        .mapNotNull { name ->
            if (packageManager.getLaunchIntentForPackage(name) == null) return@mapNotNull null
            try {
                name to packageManager.getApplicationLabel(packageManager.getApplicationInfo(name, 0)).toString()
            } catch (e: PackageManager.NameNotFoundException) {
                null
            }
        }
        .sortedBy { it.second.lowercase() }

    private fun openApp(packageName: String) {
        val intent = packageManager.getLaunchIntentForPackage(packageName)
        try {
            if (intent != null) {
                startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            }
        } catch (e: ActivityNotFoundException) {
            Log.w("NightLockActivity", "Could not open $packageName", e)
        } catch (e: SecurityException) {
            Log.w("NightLockActivity", "Could not open $packageName", e)
        }
        Toast.makeText(this, "That app could not be opened", Toast.LENGTH_LONG).show()
    }

    private fun openDialer() {
        try {
            startActivity(Intent(Intent.ACTION_DIAL))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "No phone app found", Toast.LENGTH_LONG).show()
        }
    }

    companion object {
        const val IDLE_MILLIS = 20_000L
    }
}

@Composable
fun NightScreen(
    until: String,
    toGo: String,
    onCall: () -> Unit,
    onEmergency: () -> Unit,
    onLock: () -> Unit
) = Screen(Sea.Night) {
    Spacer(Modifier.height(48.dp))
    FitText("EVERYTHING SEALED UNTIL", display(30, Sea.Stone, lineHeight = 1f))
    FitText(until.uppercase(), display(130, Sea.Lime, lineHeight = 1f))
    Label(toGo, body(18, Sea.Stone), Modifier.padding(top = 8.dp))
    Spacer(Modifier.height(32.dp))
    if (largeText()) {
        BigButton("Call", Sea.Lime, Sea.Dark, onCall, Modifier.testTag("btnNightCall"))
        Spacer(Modifier.height(12.dp))
        BigButton("Emergency", Sea.DarkStone, Sea.Stone, onEmergency, Modifier.testTag("btnNightEmergency"))
        Spacer(Modifier.height(12.dp))
        BigButton("Lock phone", Sea.DarkStone, Sea.Stone, onLock, Modifier.testTag("btnNightLockPhone"))
    } else {
        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            val radius = min((maxWidth - 24.dp) / 2 / HEX_WIDTH, 64.dp)
            // The other stones of the wall, all shut. They are decoration only.
            Canvas(Modifier.fillMaxWidth().height(radius * 2 + (radius * 1.5f + 7.dp) * 3)) {
                val r = radius.toPx()
                val across = r * HEX_WIDTH + 8.dp.toPx()
                val down = r * 1.5f + 8.dp.toPx() * 0.87f
                for (row in -1..1) {
                    val shift = if (row == 0) 0f else 0.5f
                    for (column in -3..2) {
                        val x = center.x + across * (column + shift)
                        val taken = (row == 0 && column == 0) || (row == 1 && (column == -1 || column == 0))
                        if (!taken) translate(x - r * HEX_WIDTH / 2, down * (row + 1)) {
                            drawPath(
                                hexPath(androidx.compose.ui.geometry.Size(r * HEX_WIDTH, r * 2)),
                                Color(0xFF2F352C), style = Stroke(2.dp.toPx())
                            )
                        }
                    }
                }
            }
            Honeycomb(listOf(1, 2), radius) {
                NightStone(radius, "Call", Sea.Lime, Sea.Dark, 22, "btnNightCall", onCall)
                NightStone(radius, "Emergency", Sea.DarkStone, Sea.Stone, 17, "btnNightEmergency", onEmergency)
                NightStone(radius, "Lock phone", Sea.DarkStone, Sea.Stone, 17, "btnNightLockPhone", onLock)
            }
        }
    }
    Spacer(Modifier.weight(1f))
    Label(
        "Emergency opens only the apps you chose, after 60 seconds.", body(15, Sea.Stone),
        Modifier.fillMaxWidth().padding(16.dp), TextAlign.Center
    )
}

@Composable
private fun NightStone(
    radius: androidx.compose.ui.unit.Dp,
    name: String,
    fill: Color,
    color: Color,
    size: Int,
    tag: String,
    onClick: () -> Unit
) {
    HexStone(
        radius, fill,
        Modifier.clip(HexShape).clickable(role = Role.Button, onClick = onClick).testTag(tag)
    ) { Label(name, body(size, color, FontWeight.Bold), align = TextAlign.Center) }
}
