package com.joseantony.seastone

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import com.joseantony.seastone.focus.Limits
import com.joseantony.seastone.focus.Verdict
import com.joseantony.seastone.focus.counted
import com.joseantony.seastone.ui.EmergencyOverrideActivity

class BlockActivity : AppCompatActivity() {

    private lateinit var tvBlockedMessage: TextView
    private lateinit var btnGoBack: Button
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_block)

        tvBlockedMessage = findViewById(R.id.tvBlockedMessage)
        btnGoBack = findViewById(R.id.btnGoBack)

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
        tvBlockedMessage.text = if (sealed) {
            sealedMessage(blockedPackage, appName, reason)
        } else {
            "Stay focused!\n\n$appName is blocked during focus time."
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = goToHomeScreen()
        })

        btnGoBack.setOnClickListener {
            goToHomeScreen()
        }

        // Auto-close after 3 seconds
        handler.postDelayed({
            if (!isFinishing) {
                goToHomeScreen()
            }
        }, if (sealed) 8000L else 3000L)
    }

    private fun sealedMessage(packageName: String, appName: String, reason: Verdict): String {
        val limits = Limits.get(this)
        val used = if (reason == Verdict.SEALED_TIME) {
            "You used your ${counted(limits.limitFor(packageName)?.minutes ?: 0, "minute")}."
        } else {
            "You opened it ${counted(limits.usage(packageName).opens, "time")} today."
        }
        val inList = packageName in limits.emergencyApps()
        val button = findViewById<Button>(R.id.btnBlockEmergency)
        if (inList && limits.emergencyUsesLeft() > 0) {
            button.visibility = View.VISIBLE
            button.setOnClickListener {
                startActivity(Intent(this, EmergencyOverrideActivity::class.java))
            }
        }
        val emergency = when {
            !inList -> "Emergency access does not open this app."
            limits.emergencyUsesLeft() > 0 -> "Emergency access can open it."
            else -> "No emergency uses are left today."
        }
        return "$appName\n\n$used It opens again at midnight.\n\n$emergency"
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
