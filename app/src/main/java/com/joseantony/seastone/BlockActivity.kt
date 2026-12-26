package com.joseantony.seastone

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.joseantony.seastone.focus.FocusState
import com.joseantony.seastone.focus.Limits
import com.joseantony.seastone.focus.Seals
import com.joseantony.seastone.focus.Shut
import com.joseantony.seastone.focus.Verdict
import com.joseantony.seastone.focus.counted
import com.joseantony.seastone.ui.EmergencyOverrideActivity
import com.joseantony.seastone.ui.Times
import com.joseantony.seastone.ui.theme.BigButton
import com.joseantony.seastone.ui.theme.HEX_WIDTH
import com.joseantony.seastone.ui.theme.Headline
import com.joseantony.seastone.ui.theme.Label
import com.joseantony.seastone.ui.theme.Screen
import com.joseantony.seastone.ui.theme.Sea
import com.joseantony.seastone.ui.theme.body
import com.joseantony.seastone.ui.theme.display
import com.joseantony.seastone.ui.theme.hexPath

/** What the block screen says. */
data class Blocked(
    val headline: String,
    val detail: String,
    /** Null hides the button. */
    val note: String,
    val emergency: Boolean = false
)

class BlockActivity : AppCompatActivity() {

    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val blockedPackage = intent.getStringExtra("blocked_package") ?: "Unknown App"
        val appName = try {
            packageManager.getApplicationLabel(
                packageManager.getApplicationInfo(blockedPackage, 0)
            ).toString()
        } catch (e: Exception) {
            blockedPackage
        }

        val reason = intent.getStringExtra("reason")
            ?.let { name -> Verdict.values().firstOrNull { it.name == name } } ?: Verdict.LOCKED
        val sealed = reason == Verdict.SEALED_TIME || reason == Verdict.SEALED_OPENS
        val content = if (sealed) sealedContent(blockedPackage, appName, reason)
        else lockedContent(blockedPackage, appName)
        setContent {
            BlockScreen(content, ::goToHomeScreen) {
                startActivity(Intent(this, EmergencyOverrideActivity::class.java))
            }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = goToHomeScreen()
        })

        // Auto-close after 3 seconds, or 8 when there is more to read.
        handler.postDelayed({
            if (!isFinishing) {
                goToHomeScreen()
            }
        }, if (sealed) 8000L else 3000L)
    }

    private fun lockedContent(packageName: String, appName: String): Blocked {
        val shut = Seals.get(this).shut(packageName)
        val (until, detail) = when (shut?.why) {
            Shut.Why.SEALED -> "" to "You sealed it."
            Shut.Why.OPENING -> " until midnight" to "You asked to unseal it."
            Shut.Why.SET_TIMES -> " until ${Times.clock(this, shut.until!!)}" to "You set these times."
            null -> FocusState.get(this).sessionEndsAt()
                ?.let { " until ${Times.clock(this, it)}" }.orEmpty() to "You sealed it."
        }
        val emergency = emergency(packageName)
        val note = if (emergency.second) emergency.first else "Calls still work."
        return Blocked("$appName has no power$until", detail, note, emergency.second)
    }

    private fun sealedContent(packageName: String, appName: String, reason: Verdict): Blocked {
        val limits = Limits.get(this)
        val used = if (reason == Verdict.SEALED_TIME) {
            "You used all ${counted(limits.limitFor(packageName)?.minutes ?: 0, "minute")} today."
        } else {
            "You opened it ${counted(limits.usage(packageName).opens, "time")} today."
        }
        val (note, canOpen) = emergency(packageName)
        return Blocked("$appName has no power until midnight", used, note, canOpen)
    }

    /** What to say about emergency access, and whether it can open the app. */
    private fun emergency(packageName: String): Pair<String, Boolean> {
        val limits = Limits.get(this)
        val inList = packageName in limits.emergencyApps()
        val canOpen = inList && limits.emergencyUsesLeft() > 0
        return when {
            !inList -> "No emergency access for this app"
            canOpen -> "Emergency access can open it"
            else -> "No emergency uses are left today"
        } to canOpen
    }

    private fun goToHomeScreen() {
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        startActivity(intent)
        finish()
    }

    override fun onPause() {
        super.onPause()
        finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
    }
}

@Composable
fun BlockScreen(content: Blocked, onBack: () -> Unit, onEmergency: () -> Unit) = Screen(Sea.Dark) {
    BigSealedStone()
    Spacer(Modifier.height(24.dp))
    Headline(content.headline, 36, Sea.Stone)
    Label(content.detail, body(18, Sea.Stone), Modifier.padding(top = 20.dp))
    Spacer(Modifier.weight(1f))
    Spacer(Modifier.height(24.dp))
    BigButton("Go back", Sea.Lime, Sea.Dark, onBack, Modifier.testTag("btnGoBack"))
    if (content.emergency) {
        Spacer(Modifier.height(12.dp))
        BigButton(
            "Emergency", Sea.DarkStone, Sea.Stone, onEmergency,
            Modifier.testTag("btnBlockEmergency")
        )
    }
    Label(
        content.note, body(15, Sea.Quiet),
        Modifier.fillMaxWidth().padding(top = 16.dp), TextAlign.Center
    )
}

/** The cut stone with SEALED across it. */
@Composable
private fun BigSealedStone() {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
        val outer = min(maxWidth / HEX_WIDTH, 196.dp)
        Box(
            Modifier.size(outer * HEX_WIDTH, outer * 2).drawBehind {
                drawPath(hexPath(size), Sea.Raised)
                val inner = hexPath(size, size.height * 0.085f)
                drawPath(inner, Sea.Lime)
                val c = center
                val r = size.height / 2 - size.height * 0.085f
                val half = r * HEX_WIDTH / 2
                fun face(color: Color, vararg points: Pair<Float, Float>) = drawPath(Path().apply {
                    moveTo(c.x, c.y)
                    points.forEach { lineTo(c.x + it.first, c.y + it.second) }
                    close()
                }, color)
                face(Color(0xFFD9FF70), 0f to -r, -half to -r / 2)
                face(Color(0xFFA9D336), half to r / 2, 0f to r, -half to r / 2)
            },
            contentAlignment = Alignment.Center
        ) {
            Label(
                "SEALED", display((outer.value * 0.5f).toInt(), Sea.Dark, lineHeight = 1f),
                // The headline below says the same in words.
                Modifier.clearAndSetSemantics { }
            )
        }
    }
}
