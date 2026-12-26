package com.joseantony.seastone

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.pm.ResolveInfo
import android.content.pm.ServiceInfo
import com.joseantony.seastone.data.AppDatabase
import com.joseantony.seastone.focus.FocusController
import com.joseantony.seastone.focus.Limits
import com.joseantony.seastone.focus.NightGuard
import com.joseantony.seastone.focus.NightScreens
import com.joseantony.seastone.focus.TimeSource
import com.joseantony.seastone.service.SeastoneAccessibilityService
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

val app: android.app.Application get() = RuntimeEnvironment.getApplication()

/** A clean database singleton and night state for each test. */
fun freshDatabase(): AppDatabase {
    AppDatabase::class.java.getDeclaredField("instance").apply { isAccessible = true; set(null, null) }
    NightGuard.shared = NightGuard()
    NightScreens.visible = 0
    return AppDatabase.getInstance(app)
}

fun SeastoneAccessibilityService.open(packageName: String, className: String? = null) {
    @Suppress("DEPRECATION")
    val event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
    event.packageName = packageName
    event.className = className
    onAccessibilityEvent(event)
}

/** Puts apps on the Emergency apps list, as if chosen during first setup. */
fun emergencyApps(vararg names: String) {
    app.getSharedPreferences(com.joseantony.seastone.focus.Limits.PREFS_NAME, Context.MODE_PRIVATE)
        .edit().putStringSet("emergency_apps", names.toSet()).commit()
}

/** What "Seal all" does, also for apps that a test has not installed. */
fun sealAll() {
    val apps = AppDatabase.getInstance(app).getBlockedApps() + Limits.get(app).limitedApps()
    FocusController.change(app) {
        it.sealAll(apps)
        Limits.get(app).finishSetup()
    }
}

/** Makes [packageName] look installed. */
fun install(packageName: String, label: String = packageName) {
    shadowOf(app.packageManager).installPackage(
        android.content.pm.PackageInfo().also { info ->
            info.packageName = packageName
            info.applicationInfo = android.content.pm.ApplicationInfo().also {
                it.packageName = packageName
                it.nonLocalizedLabel = label
            }
        }
    )
}

/** Moves both the clock the app reads and any posted work. */
fun advance(minutes: Long) {
    ShadowSystemClock.advanceBy(Duration.ofMinutes(minutes))
}

fun idle(millis: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))

/** Minute of the day [offset] minutes from the app's idea of now. */
fun minuteFromNow(offset: Int): Int {
    val time = Instant.ofEpochMilli(TimeSource.System.now()).atZone(ZoneId.systemDefault()).toLocalTime()
    return Math.floorMod(time.hour * 60 + time.minute + offset, 1440)
}

fun grantRequiredPermissions() {
    val admin = ComponentName(app, AdminReceiver::class.java)
    shadowOf(app.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager)
        .setActiveAdmin(admin)
    val info = AccessibilityServiceInfo()
    val resolve = ResolveInfo().apply {
        serviceInfo = ServiceInfo().apply { packageName = app.packageName }
    }
    AccessibilityServiceInfo::class.java.getDeclaredField("mResolveInfo")
        .apply { isAccessible = true; set(info, resolve) }
    shadowOf(app.getSystemService(AccessibilityManager::class.java))
        .setEnabledAccessibilityServiceList(listOf(info))
}

/** Taps what has [tag], wherever it has scrolled to, like View.performClick did. */
fun androidx.compose.ui.test.junit4.ComposeTestRule.tap(tag: String) {
    onNodeWithTag(tag).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
    waitForIdle()
}
