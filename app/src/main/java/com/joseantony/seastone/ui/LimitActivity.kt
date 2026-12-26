package com.joseantony.seastone.ui

import android.content.pm.PackageManager
import android.os.Bundle
import android.view.MenuItem
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import com.joseantony.seastone.R
import com.joseantony.seastone.focus.Blocker
import com.joseantony.seastone.focus.FocusState
import com.joseantony.seastone.focus.Limit
import com.joseantony.seastone.focus.Limits
import com.joseantony.seastone.focus.UsageHistory
import com.joseantony.seastone.focus.counted
import com.joseantony.seastone.service.SeastoneAccessibilityService

/** The daily limit for one app. */
class LimitActivity : AppCompatActivity() {

    private val lockSetup = LockSetup(this)
    private lateinit var target: String
    private val limits get() = Limits.get(this)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val name = intent.getStringExtra(EXTRA_PACKAGE)
        if (name == null || !Blocker.canLimit(this, name)) {
            Toast.makeText(this, "This app is always open", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        target = name
        setContentWithToolbar(R.layout.activity_limit)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = label()

        findViewById<TextView>(R.id.tvLimitAverage).text = averageText()
        fill(limits.pendingFor(target)?.limit ?: limits.limitFor(target) ?: Limit())
        findViewById<Button>(R.id.btnLimitSave).setOnClickListener { save() }
        findViewById<Button>(R.id.btnLimitCancel).setOnClickListener {
            limits.cancelPending(target)
            fill(limits.limitFor(target) ?: Limit())
            render()
        }
        render()
    }

    private fun averageText(): String {
        val average = UsageHistory.averageMinutes(this, target)
            ?: return "Allow Usage access in Settings to see how long you use it."
        return "You used it about ${counted(average, "minute")} a day this week."
    }

    private fun fill(limit: Limit) {
        findViewById<EditText>(R.id.etLimitMinutes).setText(limit.minutes?.toString().orEmpty())
        findViewById<EditText>(R.id.etLimitOpens).setText(limit.opens?.toString().orEmpty())
        findViewById<SwitchCompat>(R.id.switchLimitPause).isChecked = limit.pause
    }

    private fun number(id: Int): Int? =
        findViewById<EditText>(id).text.toString().toIntOrNull()?.takeIf { it > 0 }

    private fun save() {
        val wanted = Limit(
            number(R.id.etLimitMinutes),
            number(R.id.etLimitOpens),
            findViewById<SwitchCompat>(R.id.switchLimitPause).isChecked
        )
        lockSetup.beforeLock {
            // Note how the clock stands before there is anything to win by moving it.
            FocusState.get(this).noteClock()
            limits.setLimit(target, wanted)
            val message = when {
                !SeastoneAccessibilityService.isEnabled(this) ->
                    "Saved. Turn on the Accessibility Service so limits work."
                limits.pendingFor(target) != null -> "Saved. The easier part starts tomorrow."
                else -> "Saved"
            }
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            render()
        }
    }

    private fun render() {
        val now = limits.limitFor(target) ?: Limit()
        val pending = limits.pendingFor(target)
        findViewById<TextView>(R.id.tvLimitNow).text = "Today: ${LimitText.of(now)}"
        findViewById<TextView>(R.id.tvLimitPending).apply {
            visibility = if (pending == null) View.GONE else View.VISIBLE
            text = pending?.let { "Starts tomorrow: ${LimitText.of(it.limit)}" }
        }
        findViewById<Button>(R.id.btnLimitCancel).visibility =
            if (pending == null) View.GONE else View.VISIBLE
    }

    private fun label(): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(target, 0)).toString()
    } catch (e: PackageManager.NameNotFoundException) {
        target
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            finish()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    companion object {
        const val EXTRA_PACKAGE = "limit_package"
    }
}
