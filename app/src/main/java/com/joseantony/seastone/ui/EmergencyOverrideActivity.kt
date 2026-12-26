package com.joseantony.seastone.ui

import android.content.pm.PackageManager
import android.os.Bundle
import android.os.CountDownTimer
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import com.joseantony.seastone.R
import com.joseantony.seastone.data.AppDatabase
import com.joseantony.seastone.focus.FocusController
import com.joseantony.seastone.focus.FocusState
import com.joseantony.seastone.focus.Limits
import com.joseantony.seastone.focus.NightScreens

class EmergencyOverrideActivity : AppCompatActivity() {

    private lateinit var database: AppDatabase
    private lateinit var tvEmergencyTitle: TextView
    private lateinit var tvEmergencyMessage: TextView
    private lateinit var btnConfirmOverride: Button
    private lateinit var btnCancel: Button
    private lateinit var progressBar: ProgressBar

    private var waitTimer: CountDownTimer? = null
    private var canOverride = false
    private val WAIT_SECONDS = 60 // Must wait 60 seconds for emergency override

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_emergency_override)

        database = AppDatabase.getInstance(this)

        tvEmergencyTitle = findViewById(R.id.tvEmergencyTitle)
        tvEmergencyMessage = findViewById(R.id.tvEmergencyMessage)
        btnConfirmOverride = findViewById(R.id.btnConfirmOverride)
        btnCancel = findViewById(R.id.btnCancel)
        progressBar = findViewById(R.id.progressBarEmergency)

        btnConfirmOverride.isEnabled = false
        btnConfirmOverride.alpha = 0.5f

        // Back does nothing: wait, or choose Cancel.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = Unit
        })

        btnCancel.setOnClickListener {
            finish()
        }

        btnConfirmOverride.setOnClickListener {
            if (canOverride) {
                performEmergencyOverride()
            }
        }

        // The 60 second wait is longer than many screen timeouts.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        showWhatWillOpen()
        startWaitTimer()
    }

    private var somethingToOpen = false

    private fun showWhatWillOpen() {
        val limits = Limits.get(this)
        val names = limits.emergencyApps().mapNotNull { name ->
            try {
                packageManager.getApplicationLabel(packageManager.getApplicationInfo(name, 0)).toString()
            } catch (e: PackageManager.NameNotFoundException) {
                null // No longer installed.
            }
        }.sorted()
        val left = limits.emergencyUsesLeft()
        somethingToOpen = names.isNotEmpty() && left > 0
        findViewById<TextView>(R.id.tvEmergencyApps).text = when {
            left <= 0 -> "No uses left today. Calls still work."
            names.isEmpty() -> "Your Emergency apps list is empty. Calls still work."
            else -> "These apps will open for 30 minutes:\n" + names.joinToString("\n") +
                "\n\nEverything else stays closed.\nUses left today: $left"
        }
    }

    override fun onStart() {
        super.onStart()
        NightScreens.visible++
    }

    override fun onStop() {
        super.onStop()
        NightScreens.visible--
    }

    private fun startWaitTimer() {
        tvEmergencyMessage.text = "Please wait $WAIT_SECONDS seconds and think about what you need."

        waitTimer = object : CountDownTimer((WAIT_SECONDS * 1000).toLong(), 1000) {
            override fun onTick(millisUntilFinished: Long) {
                val secondsRemaining = (millisUntilFinished / 1000).toInt()
                progressBar.progress = (WAIT_SECONDS - secondsRemaining)
                tvEmergencyMessage.text = "Please wait $secondsRemaining seconds and think about what you need."
            }

            override fun onFinish() {
                canOverride = somethingToOpen
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                btnConfirmOverride.isEnabled = canOverride
                btnConfirmOverride.alpha = if (canOverride) 1.0f else 0.5f
                tvEmergencyMessage.text = "The wait is over."
                progressBar.visibility = View.GONE
            }
        }.start()

        progressBar.max = WAIT_SECONDS
        progressBar.progress = 0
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
        finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        waitTimer?.cancel()
    }
}
