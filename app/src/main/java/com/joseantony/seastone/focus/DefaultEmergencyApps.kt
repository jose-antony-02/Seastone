package com.joseantony.seastone.focus

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Telephony

/** The starting Emergency apps: the phone's own gallery, email, maps and messages. */
object DefaultEmergencyApps {
    fun find(context: Context): Set<String> {
        val pm = context.packageManager
        val browsers = pm.queryIntentActivities(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
                .addCategory(Intent.CATEGORY_BROWSABLE),
            PackageManager.MATCH_ALL
        ).map { it.activityInfo.packageName }.toSet()

        val chosen = listOf(
            Intent.CATEGORY_APP_GALLERY, Intent.CATEGORY_APP_EMAIL, Intent.CATEGORY_APP_MAPS
        ).mapNotNull { category ->
            val intent = Intent(Intent.ACTION_MAIN).addCategory(category)
            val found = pm.queryIntentActivities(intent, 0).map { it.activityInfo.packageName }
            val preferred = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.packageName
            preferred?.takeIf { it in found } ?: found.firstOrNull()
        } + listOfNotNull(Telephony.Sms.getDefaultSmsPackage(context))

        // "android" is the system's chooser, not an app.
        return (chosen.toSet() - browsers) - "android"
    }
}
