package com.joseantony.seastone.ui

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.appcompat.app.AlertDialog
import com.joseantony.seastone.AdminReceiver
import com.joseantony.seastone.R

/** The system screens where the user grants what Seastone needs. */
object Permissions {
    fun openAccessibility(activity: Activity) {
        AlertDialog.Builder(activity)
            .setTitle("Let Seastone see the open app")
            .setMessage(
                activity.getString(R.string.accessibility_service_description) +
                    "\n\nTo turn it on: tap Open Settings, choose Seastone and switch it on."
            )
            .setPositiveButton("Open Settings") { _, _ ->
                activity.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            .setNegativeButton("Cancel", null)
            .setNeutralButton(R.string.phone_says_no) { _, _ -> showPhoneSaysNo(activity) }
            .show()
    }

    /** Android blocks this switch for apps installed from outside a store. */
    fun showPhoneSaysNo(activity: Activity) {
        AlertDialog.Builder(activity)
            .setTitle(R.string.phone_says_no)
            .setMessage(R.string.phone_says_no_steps)
            .setPositiveButton(R.string.open_app_info) { _, _ -> openAppInfo(activity) }
            .setNegativeButton("Close", null)
            .show()
    }

    fun openAppInfo(activity: Activity) {
        activity.startActivity(
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", activity.packageName, null)
            )
        )
    }

    fun requestAdmin(activity: Activity) {
        activity.startActivity(
            Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, ComponentName(activity, AdminReceiver::class.java))
                .putExtra(
                    DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                    activity.getString(R.string.admin_description)
                )
        )
    }

    fun openUsageAccess(activity: Activity) {
        activity.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
    }

    fun openNotificationSettings(activity: Activity) {
        activity.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName)
        )
    }
}
