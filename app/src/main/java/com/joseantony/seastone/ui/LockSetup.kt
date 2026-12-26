package com.joseantony.seastone.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.joseantony.seastone.MainActivity
import com.joseantony.seastone.focus.FocusState

/**
 * The questions asked when the user first starts a lock. Create it as a field of
 * the activity, so that the permission result can be registered in time.
 */
class LockSetup(private val activity: AppCompatActivity) {

    private val notificationRequest =
        activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) {
                Toast.makeText(
                    activity, "Reminders are off. You can allow them in Settings.", Toast.LENGTH_LONG
                ).show()
            }
        }

    /** Runs [start], first asking about protection if that was never answered. */
    fun beforeLock(start: () -> Unit) {
        val state = FocusState.get(activity)
        if (state.protectionAsked) {
            startThenAskForNotifications(start)
            return
        }
        AlertDialog.Builder(activity)
            .setTitle("Protect Seastone while sealed?")
            .setMessage(PROTECTION_EXPLANATION)
            .setPositiveButton("Protect") { _, _ ->
                state.setProtection(true)
                startThenAskForNotifications(start)
            }
            .setNegativeButton("No thanks") { _, _ ->
                state.setProtection(false)
                startThenAskForNotifications(start)
            }
            .show()
    }

    private fun startThenAskForNotifications(start: () -> Unit) {
        start()
        val prefs = activity.getSharedPreferences(MainActivity.PREFS_NAME, Context.MODE_PRIVATE)
        if (!notificationsGranted(activity) && !prefs.getBoolean(KEY_ASKED, false)) {
            prefs.edit().putBoolean(KEY_ASKED, true).apply()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notificationRequest.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    companion object {
        private const val KEY_ASKED = "notifications_asked"

        const val PROTECTION_EXPLANATION =
            "While something is sealed, Seastone sends you " +
                "Home if you open the pages that switch it off: its accessibility and device " +
                "admin pages, its app info page and its uninstall screen. The rest of Settings " +
                "keeps working.\n\nIt may not recognise these pages on every phone or " +
                "language, and it cannot stop safe mode. It ends when nothing is sealed, " +
                "and you cannot turn it off before then.\n\nA sealed app has no end time. " +
                "While one is sealed, Seastone cannot be removed until you unseal it and " +
                "midnight has passed."

        fun notificationsGranted(context: Context): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
    }
}
