package com.focusguard.ui

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.CountDownTimer
import android.widget.Button
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import com.focusguard.R
import com.focusguard.data.AppDatabase
import com.focusguard.focus.Limits

/** Ten quiet seconds before an app set to "Pause first" opens. */
class PauseActivity : AppCompatActivity() {

    private var timer: CountDownTimer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_pause)
        val target = intent.getStringExtra(EXTRA_PACKAGE)
        if (target == null) {
            finish()
            return
        }

        val limits = Limits.get(this)
        val usage = limits.usage(target)
        val limit = limits.limitFor(target)
        val facts = mutableListOf("Opened ${times(usage.opens)} today")
        limit?.opens?.let { facts.add("Openings left: ${(it - usage.opens).coerceAtLeast(0)}") }
        limit?.minutes?.let {
            facts.add("Time left: ${(it - usage.usedMillis / 60_000).coerceAtLeast(0)} minutes")
        }
        findViewById<TextView>(R.id.tvPauseName).text = "Do you want ${label(target)}?"
        findViewById<TextView>(R.id.tvPauseFacts).text = facts.joinToString("\n")

        val open = findViewById<Button>(R.id.btnPauseOpen)
        open.isEnabled = false
        open.setOnClickListener { openApp(target) }
        findViewById<Button>(R.id.btnPauseNeverMind).setOnClickListener {
            AppDatabase.getInstance(this).recordNeverMind()
            goHome()
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = goHome()
        })

        timer = object : CountDownTimer(WAIT_MILLIS, 1000) {
            override fun onTick(millisUntilFinished: Long) {
                open.text = "Open in ${(millisUntilFinished + 999) / 1000}"
            }

            override fun onFinish() {
                open.text = "Open"
                open.isEnabled = true
            }
        }.start()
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

    private fun times(count: Int) = if (count == 1) "1 time" else "$count times"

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
