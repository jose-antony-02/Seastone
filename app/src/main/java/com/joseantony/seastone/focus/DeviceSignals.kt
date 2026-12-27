package com.joseantony.seastone.focus

import android.app.AlarmManager
import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.PowerManager
import android.os.UserManager
import android.provider.AlarmClock
import com.joseantony.seastone.AdminReceiver

/** Reads the phone's state for [NightRules]. None of this needs a new permission. */
object DeviceSignals {
    private val alarms = AlarmWatch()

    fun situation(context: Context, state: FocusState, foreground: String?): NightSituation =
        NightSituation(
            nightBlocking = state.isNightBlockingNow(),
            foreground = foreground,
            userUnlocked = context.getSystemService(UserManager::class.java).isUserUnlocked,
            interactive = context.getSystemService(PowerManager::class.java).isInteractive,
            keyguardLocked = context.getSystemService(KeyguardManager::class.java).isKeyguardLocked,
            callInProgress = callInProgress(context),
            alarmRinging = alarmRinging(context),
            ownScreenVisible = NightScreens.visible > 0,
            emergencyAccess = state.overrideEndsAt() != null
        )

    /** Ringing, on a call, or in a VoIP call: the audio mode covers them all. */
    fun callInProgress(context: Context): Boolean =
        context.getSystemService(AudioManager::class.java).mode != AudioManager.MODE_NORMAL

    /**
     * A call made inside an app, or something ringing. An answered phone call is
     * not one: it happens in the dialer, which is always open anyway.
     */
    fun appCallOrRinging(context: Context): Boolean {
        val mode = context.getSystemService(AudioManager::class.java).mode
        return mode == AudioManager.MODE_IN_COMMUNICATION || mode == AudioManager.MODE_RINGTONE
    }

    fun alarmRinging(context: Context): Boolean {
        val now = System.currentTimeMillis()
        alarms.update(now, context.getSystemService(AlarmManager::class.java).nextAlarmClock?.triggerTime)
        val sounding = context.getSystemService(AudioManager::class.java)
            .activePlaybackConfigurations
            .any { it.audioAttributes.usage == AudioAttributes.USAGE_ALARM }
        return sounding || alarms.ringing(now)
    }

    fun apps(context: Context): NightApps {
        val keyboards = Blocker.keyboards(context)
        return NightApps(
            ownPackage = context.packageName,
            alwaysAllowed = SYSTEM_PACKAGES + SystemLookups.get(context).dialers + keyboards,
            clocks = clocks(context),
            emergencyOpen = Limits.get(context).emergencyApps() - SystemLookups.get(context).homes,
            isHelper = { SystemLookups.isHelper(context, it) }
        )
    }

    fun clocks(context: Context): Set<String> =
        listOf(AlarmClock.ACTION_SHOW_ALARMS, AlarmClock.ACTION_SET_ALARM)
            .flatMap { context.packageManager.queryIntentActivities(Intent(it), 0) }
            .map { it.activityInfo.packageName }
            .toSet() + listOfNotNull(
            context.getSystemService(AlarmManager::class.java).nextAlarmClock?.showIntent?.creatorPackage
        )

    fun isAdmin(context: Context): Boolean =
        context.getSystemService(DevicePolicyManager::class.java)
            .isAdminActive(ComponentName(context, AdminReceiver::class.java))

    /** Parts of the system that open over other apps and must never be closed. */
    fun isSystemPart(packageName: String): Boolean = packageName in SYSTEM_PACKAGES

    /**
     * Whether [packageName] is where calls and emergencies are handled, which must
     * never be covered or locked away for the sake of another window.
     */
    fun isPhoneApp(context: Context, packageName: String): Boolean =
        packageName in PHONE_PACKAGES || packageName in SystemLookups.get(context).dialers

    private val PHONE_PACKAGES = setOf(
        "com.android.phone",
        "com.android.server.telecom",
        "com.android.incallui",
        "com.samsung.android.incallui",
        "com.android.emergency",
        "com.google.android.apps.safetyhub"
    )

    /** Settings is deliberately absent. */
    private val SYSTEM_PACKAGES = setOf(
        "android",
        "com.android.systemui",
        "com.android.phone",
        "com.android.server.telecom",
        "com.android.incallui",
        "com.samsung.android.incallui",
        "com.android.emergency",
        "com.google.android.apps.safetyhub",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.intentresolver"
    )
}

/** How many of the screens that may be used at night are showing. */
object NightScreens {
    var visible = 0
    /** Counts appearances of the Night Lock screen, to tell that a launch worked. */
    var shown = 0
}
