package com.joseantony.seastone.service

import com.joseantony.seastone.AppMonitorService
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.joseantony.seastone.NightLockActivity
import com.joseantony.seastone.focus.BlockGate
import com.joseantony.seastone.focus.Blocker
import com.joseantony.seastone.focus.DeviceSignals
import com.joseantony.seastone.focus.FocusState
import com.joseantony.seastone.focus.Limits
import com.joseantony.seastone.focus.NightAction
import com.joseantony.seastone.focus.NightGuard
import com.joseantony.seastone.focus.NightRules
import com.joseantony.seastone.focus.NightScreens
import com.joseantony.seastone.focus.SystemLookups
import com.joseantony.seastone.focus.ScreenInfo
import com.joseantony.seastone.focus.Seals
import com.joseantony.seastone.focus.TamperRules
import com.joseantony.seastone.focus.UsageHistory
import com.joseantony.seastone.focus.Verdict
import com.joseantony.seastone.ui.PauseActivity
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class SeastoneAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())

    /**
     * Asking for the active window waits on the front app's own UI thread, for up
     * to 5 seconds, so it is done away from the main thread.
     */
    internal var queryExecutor: Executor = Executors.newSingleThreadExecutor()

    /** The package of the active window. Replaceable in tests. */
    internal var readActivePackage: () -> String? =
        { rootInActiveWindow?.packageName?.toString() }

    /** An app's window on the screen; [active] is the one being used. */
    internal data class AppWindow(
        val packageName: String,
        val active: Boolean,
        val pictureInPicture: Boolean = false,
        /** Asks Android to close the window; false if it would not. */
        val dismiss: () -> Boolean = { false }
    )

    /** Every app window on screen, or null if unknown. Replaceable in tests. */
    internal var readWindows: () -> List<AppWindow>? = {
        windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .mapNotNull { window ->
                window.root?.let { root ->
                    root.packageName?.toString()?.let {
                        AppWindow(it, window.isActive, window.isInPictureInPictureMode) { dismiss(root) }
                    }
                }
            }
    }

    /** What a screen reader does to close a small video window. */
    private fun dismiss(root: AccessibilityNodeInfo): Boolean {
        // Usually offered by the window's root, sometimes by something just under it.
        val children = (0 until root.childCount).asSequence().mapNotNull { root.getChild(it) }
        val closer = (sequenceOf(root) + children).firstOrNull { node ->
            node.actionList.any { it.id == AccessibilityNodeInfo.ACTION_DISMISS }
        }
        return closer?.performAction(AccessibilityNodeInfo.ACTION_DISMISS) == true
    }

    private var windowQueryPending = false
    /** Apps that should not be there, at the last look beside the one in use. */
    private var seenBeside = emptySet<String>()
    private var cleanLooks = 0
    private var sentHomeForWindow = false
    /** Video windows asked to close, and how many looks ago. */
    private val videoLooks = HashMap<String, Int>()
    /** Video windows the phone was locked for, and how many looks they have been gone. */
    private val lockedFor = HashMap<String, Int>()

    /** Counts activity openings, to drop window answers that one has overtaken. */
    private var activityOpenings = 0
    private var latestActivity: String? = null
    private var lastOpenedAt = 0L
    private var tickQueryPending = false
    private var screenReadPending = false
    private var destroyed = false
    private val activities = HashMap<ComponentName, Boolean>()

    /**
     * Events alone miss some cases: a lock or the end of an override while a
     * blocked app is already open. So also look at the active window regularly.
     */
    private val tick = object : Runnable {
        override fun run() {
            watchAlarms()
            noteWatching()
            val watching = getSystemService(PowerManager::class.java).isInteractive &&
                !getSystemService(KeyguardManager::class.java).isKeyguardLocked
            // A dark or locked screen is not use.
            if (!watching) stopTiming()
            else lookAtWindows()
            if (!tickQueryPending && watching && needsLook()) {
                tickQueryPending = true
                withActivePackage { active ->
                    tickQueryPending = false
                    active?.let { check(it) }
                }
            }
            handler.postDelayed(this, TICK_MILLIS)
        }
    }

    /**
     * The window in use is not the only one: split screen, floating windows and
     * picture-in-picture show more. So at night every app window is looked at.
     */
    private fun lookAtWindows() {
        val now = SystemClock.elapsedRealtime()
        if (!FocusState.get(this).isNightBlockingNow() || NightGuard.shared.isSuspended(now)) {
            seenBeside = emptySet()
            sentHomeForWindow = false
            videoLooks.clear()
            lockedFor.clear()
            return
        }
        if (windowQueryPending) return
        windowQueryPending = true
        queryExecutor.execute {
            val seen = try {
                readWindows()
            } catch (e: RuntimeException) {
                // Then only the app in use is checked, as before.
                Log.w(TAG, "Could not read the windows", e)
                null
            }
            onMain {
                windowQueryPending = false
                if (seen == null) seenBeside = emptySet() else judgeWindows(seen)
            }
        }
    }

    /**
     * A video window is asked to close at once. Otherwise, and for a video that
     * will not close: windows overlap for a moment while apps change, so a stranger
     * must be there on two looks running before anything is done.
     */
    private fun judgeWindows(seen: List<AppWindow>) {
        val guard = NightGuard.shared
        val now = SystemClock.elapsedRealtime()
        guard.failOpen(now, ::logFailure) {
            val state = FocusState.get(this)
            val apps = DeviceSignals.apps(this)
            // The one in use is dealt with already, unless it is a video window.
            val strangers = seen.filter { !it.active || it.pictureInPicture }
                .filter { it.packageName != packageName }
                .filter { !guard.isWeak(now) || !staysWhenWeak(it.packageName) }
                .filter {
                    val situation = DeviceSignals.situation(this, state, it.packageName)
                    NightRules.decide(situation, apps) == NightAction.SHOW_SCREEN
                }
            val videos = strangers.filter { it.pictureInPicture }.associateBy { it.packageName }
            val others = strangers.map { it.packageName }.toSet() - videos.keys

            videoLooks.keys.retainAll(videos.keys)
            lockedFor.keys.toList().forEach {
                val gone = if (it in videos) 0 else lockedFor.getValue(it) + 1
                if (gone >= 2) lockedFor.remove(it) else lockedFor[it] = gone
            }
            videos.values.forEach { video ->
                videoLooks[video.packageName] = (videoLooks[video.packageName] ?: -1) + 1
                close(video)
            }

            val stayed = others intersect seenBeside
            seenBeside = others
            cleanLooks = if (strangers.isEmpty()) cleanLooks + 1 else 0
            if (cleanLooks >= 2) sentHomeForWindow = false

            // Nothing may cover or lock away the phone app while it is in use.
            if (phoneInUse(seen)) return@failOpen true
            val stuck = videos.keys.firstOrNull { videoLooks.getValue(it) >= 2 }
            val target = stayed.firstOrNull() ?: stuck ?: return@failOpen true
            // The next step needs two new looks.
            seenBeside = emptySet()
            if (target in videoLooks) videoLooks[target] = 0
            shutWindow(target, target in videos)
            true
        }
    }

    /** A refusal or an error only means that it did not close. */
    private fun close(video: AppWindow) = queryExecutor.execute {
        try {
            video.dismiss()
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not close the video window", e)
        }
    }

    /** With no window in use, as under the notification shade, a phone app on screen counts. */
    private fun phoneInUse(seen: List<AppWindow>): Boolean {
        val inUse = seen.filter { it.active && !it.pictureInPicture }
        return inUse.ifEmpty { seen }.any { DeviceSignals.isPhoneApp(this, it.packageName) }
    }

    /**
     * The night screen first, then Home as well, and at last a locked phone. A
     * video that outlives a lock is not locked for again while it stays.
     */
    private fun shutWindow(stranger: String, video: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (NightGuard.shared.isWeak(now)) {
            // Home would not move a video window.
            if (!video) performGlobalAction(GLOBAL_ACTION_HOME)
        } else if (NightScreens.visible == 0) {
            showNightScreen(stranger)
        } else if (stranger in lockedFor) {
            return
        } else if (!sentHomeForWindow) {
            sentHomeForWindow = true
            performGlobalAction(GLOBAL_ACTION_HOME)
            showNightScreen(stranger)
        } else {
            sentHomeForWindow = false
            if (NightGuard.shared.tryLock(now)) {
                lockPhone(this)
                if (video) lockedFor[stranger] = 0
            }
        }
    }

    private val limits get() = Limits.get(this)
    private var missedTimeAdded = false
    private var lastMarkedAt = 0L

    /** Records that limits are being watched, so that only real gaps get filled in. */
    private fun noteWatching() {
        val now = SystemClock.elapsedRealtime()
        if (!missedTimeAdded || now - lastMarkedAt < MARK_MILLIS) return
        lastMarkedAt = now
        safely(Unit) { if (limits.limitedApps().isNotEmpty()) limits.markCounted() }
    }

    /** A fault in the limits must never stop the service. */
    private fun <T> safely(otherwise: T, action: () -> T): T = try {
        action()
    } catch (e: RuntimeException) {
        Log.e(TAG, "The limits failed", e)
        otherwise
    }

    private fun stopTiming() = safely(Unit) { limits.away() }

    /** Makes the next tick ask again: a pause or block screen may not have appeared. */
    private fun lookAgain() {
        lastLookAt = SystemClock.elapsedRealtime() - IDLE_LOOK_MILLIS
    }
    private var lastLookAt = 0L
    private val pauseGate = BlockGate()

    /**
     * Whether the tick must ask what is in front: always while something is
     * blocking or a limited app is being timed, and now and then while limits
     * exist, in case an opening was missed.
     */
    private fun needsLook(): Boolean {
        val now = SystemClock.elapsedRealtime()
        val needed = isAnythingBlocking() || safely(false) {
            limits.timing != null ||
                (now - lastLookAt >= IDLE_LOOK_MILLIS &&
                    // Set times can start while their app is already in front.
                    (limits.limitedApps().isNotEmpty() || Seals.get(this).apps().isNotEmpty()))
        }
        if (needed) lastLookAt = now
        return needed
    }

    /** Reads the active window in the background and answers on the main thread. */
    private fun withActivePackage(evenIfOvertaken: Boolean = false, then: (String?) -> Unit) {
        val openings = activityOpenings
        queryExecutor.execute {
            val active = try {
                readActivePackage()
            } catch (e: RuntimeException) {
                Log.w(TAG, "Could not read the active window", e)
                null
            }
            onMain {
                // Something newer has opened since: the answer is out of date.
                when {
                    openings == activityOpenings -> then(active)
                    evenIfOvertaken -> then(null)
                    else -> tickQueryPending = false
                }
            }
        }
    }

    private fun onMain(action: () -> Unit) {
        if (Looper.myLooper() == handler.looper) action()
        else handler.post { if (!destroyed) action() }
    }

    private var screenRequested = false

    /** So that unlocking the phone brings up Night Lock at once. */
    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            handler.postDelayed({ withActivePackage { active -> active?.let { check(it) } } }, RECHECK_MILLIS)
        }
    }
    private var receiverRegistered = false

    /** Stops the clock on a limited app as soon as the screen goes dark. */
    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = stopTiming()
    }

    /** Android only tells of the next alarm, so it has to be noted in advance. */
    private fun watchAlarms() {
        val state = FocusState.get(this)
        // A limited clock app must also be recognised while its alarm rings.
        if (!state.nightEnabled && state.nightEndsAt() == null && !state.isBlockingNow() &&
            safely(true) { limits.limitedApps().isEmpty() && Seals.get(this).apps().isEmpty() }
        ) return
        NightGuard.shared.failOpen(SystemClock.elapsedRealtime(), ::logFailure) {
            DeviceSignals.alarmRinging(this)
        }
    }

    private fun isAnythingBlocking(): Boolean {
        val state = FocusState.get(this)
        return Blocker.anythingShut(this, state) || state.isNightBlockingNow() || state.isProtectingNow()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        serviceInfo = serviceInfo.apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
            packageNames = null // Monitor all packages
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            notificationTimeout = 100
            flags = AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS or
                AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
        isConnected = true
        instance = this
        if (!receiverRegistered) {
            ContextCompat.registerReceiver(
                this, unlockReceiver, IntentFilter(Intent.ACTION_USER_PRESENT),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            ContextCompat.registerReceiver(
                this, screenOffReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            receiverRegistered = true
        }
        // Read now: timing that starts meanwhile would move it.
        val countedUpTo = safely(0L) { limits.countedUpTo() }
        queryExecutor.execute {
            try {
                UsageHistory.addMissedTime(this, limits, FocusState.get(this), countedUpTo)
            } catch (e: RuntimeException) {
                Log.w(TAG, "Could not read the usage records", e)
            }
            onMain { missedTimeAdded = true }
        }
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val packageName = event.packageName?.toString() ?: return
        if (Blocker.isTransient(this, packageName)) return
        val className = event.className?.toString()
        // Remember the activity, not the dialogs and views inside it.
        className?.takeIf { !it.startsWith("android.") }
            ?.let { activityClass = packageName to it }

        // The night screen's own news never calls for the night screen: by the
        // time it arrives, an allowed app may be in front. The tick still looks.
        if (packageName == this.packageName && className == NightLockActivity::class.java.name) {
            latestActivity = packageName
            return
        }

        // A home screen's news often arrives after the app opened from it, so at
        // night it is only acted on if that home screen really is in front.
        if (FocusState.get(this).isNightBlockingNow() && packageName in SystemLookups.get(this).homes) {
            val time = event.eventTime
            withActivePackage { active ->
                when (active) {
                    packageName -> {
                        latestActivity = packageName
                        check(packageName)
                    }
                    // Unreadable: believe it unless something newer has opened.
                    null -> if (time >= lastOpenedAt) check(packageName)
                    else -> checkWhenInFront(packageName, 0)
                }
            }
            return
        }

        // An activity that has just opened says by itself what is in front.
        val fresh = SystemClock.uptimeMillis() - event.eventTime <= FRESH_EVENT_MILLIS &&
            event.eventTime >= lastOpenedAt
        if (fresh && className != null && isActivity(packageName, className)) {
            activityOpenings++
            lastOpenedAt = event.eventTime
            latestActivity = packageName
            check(packageName)
            return
        }

        // A dialog, popup, overlay or late event: ask what is really in front.
        withActivePackage { active ->
            // Old news from Seastone must not cover an app opened since.
            val overtaken = active == null && packageName == this.packageName &&
                latestActivity != null && latestActivity != packageName
            if (overtaken) {
                return@withActivePackage
            } else if (active == null || active == packageName) {
                check(packageName)
            } else {
                // Either an app already left, or the window has not caught up yet.
                checkWhenInFront(packageName, 0)
            }
        }
    }

    /**
     * A window can take a second or two to become the active one, above all when
     * a link opens an app. So look a few more times, then leave it to the tick.
     */
    private fun checkWhenInFront(packageName: String, attempt: Int) {
        val wait = RECHECK_AFTER_MILLIS.getOrNull(attempt) ?: return
        handler.postDelayed({
            withActivePackage {
                if (it == packageName) check(packageName)
                else checkWhenInFront(packageName, attempt + 1)
            }
        }, wait)
    }

    private fun isActivity(packageName: String, className: String): Boolean {
        if (activities.size > MAX_CACHED_ACTIVITIES) activities.clear()
        return activities.getOrPut(ComponentName(packageName, className)) {
            try {
                packageManager.getActivityInfo(ComponentName(packageName, className), 0)
                true
            } catch (e: PackageManager.NameNotFoundException) {
                false
            }
        }
    }

    private fun check(packageName: String) {
        if (Blocker.isTransient(this, packageName)) return
        val state = FocusState.get(this)
        if (checkNight(state, packageName)) {
            stopTiming()
            return
        }
        checkTamper(state, packageName)
        when (val verdict = Blocker.verdict(this, state, packageName)) {
            Verdict.ALLOW -> {
                Blocker.userIsElsewhere()
                // A system dialog over an app is still the same visit to that app.
                if (!DeviceSignals.isSystemPart(packageName)) timeUse(packageName)
            }
            Verdict.PAUSE -> {
                stopTiming()
                lookAgain()
                showPause(packageName)
            }
            else -> {
                stopTiming()
                lookAgain()
                Blocker.block(this, packageName, verdict) { performGlobalAction(GLOBAL_ACTION_HOME) }
            }
        }
    }

    private fun timeUse(packageName: String) = safely(Unit) {
        limits.seen(packageName)
        if (limits.takeWarning(packageName)) {
            limits.minutesLeft(packageName)?.let { NotificationHelper(this).showTimeLeft(packageName, it) }
        }
    }

    /** Opened over the app. If Android refuses, the app stays usable and we try again. */
    private fun showPause(packageName: String) {
        if (!pauseGate.tryPass(packageName, SystemClock.elapsedRealtime())) return
        startActivity(
            Intent(this, PauseActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                .putExtra(PauseActivity.EXTRA_PACKAGE, packageName)
        )
    }

    private var activityClass = "" to ""
    private var lastGuardedAt = -GUARD_COOLDOWN_MILLIS

    /** Sends the user Home from a page that would switch Seastone off. */
    private fun checkTamper(state: FocusState, packageName: String) {
        if (!TamperRules.isCandidate(packageName) || !state.isProtectingNow()) return
        val className = activityClass.second.takeIf { activityClass.first == packageName }.orEmpty()
        // Reading the page asks Settings for each node, so not on the main thread.
        if (screenReadPending) return
        screenReadPending = true
        queryExecutor.execute {
            val guarded = try {
                readScreen(packageName, className)
                    ?.let { TamperRules.disablesUs(it, ScreenReader.identity(this)) } == true
            } catch (e: RuntimeException) {
                Log.w(TAG, "Could not read the page", e)
                false
            }
            onMain {
                screenReadPending = false
                if (guarded) leaveGuardedPage(state)
            }
        }
    }

    private fun leaveGuardedPage(state: FocusState) {
        val now = SystemClock.elapsedRealtime()
        if (!state.isProtectingNow() || now - lastGuardedAt < GUARD_COOLDOWN_MILLIS) return
        lastGuardedAt = now
        performGlobalAction(GLOBAL_ACTION_HOME)
        val during = if (state.nightEndsAt() != null) "Night seal is on" else "an app is sealed"
        Toast.makeText(this, "Seastone is protected while $during", Toast.LENGTH_LONG).show()
    }

    /** Replaceable in tests, which cannot build a window's contents. */
    internal var readScreen: (String, String) -> ScreenInfo? = { packageName, className ->
        rootInActiveWindow?.takeIf { it.packageName?.toString() == packageName }?.let { root ->
            ScreenInfo(packageName, className, ScreenReader.texts(root))
        }
    }

    /** True when Night Lock has dealt with this app and app blocking must not. */
    private fun checkNight(state: FocusState, packageName: String): Boolean {
        val guard = NightGuard.shared
        val now = SystemClock.elapsedRealtime()
        if (!state.isNightBlockingNow() || guard.isSuspended(now)) return false
        return guard.failOpen(now, ::logFailure) {
            val apps = DeviceSignals.apps(this)
            val situation = DeviceSignals.situation(this, state, packageName)
            val shut = NightRules.decide(situation, apps) == NightAction.SHOW_SCREEN
            if (shut && !guard.isWeak(now)) {
                showNightScreen(packageName)
                true
            } else if (shut && !staysWhenWeak(packageName)) {
                // Needs no screen of ours, so it works when that will not show.
                performGlobalAction(GLOBAL_ACTION_HOME)
                true
            } else {
                // Calling must stay possible even if the dialer is on the block list.
                packageName in apps.alwaysAllowed
            }
        }
    }

    /** Left alone by the weaker guard: somewhere to go, and the way to Emergency. */
    private fun staysWhenWeak(packageName: String): Boolean =
        packageName == this.packageName || packageName in SystemLookups.get(this).homes

    private fun showNightScreen(over: String, isRetry: Boolean = false) {
        if (screenRequested) return
        screenRequested = true
        val shownBefore = NightScreens.shown
        // Opened straight over the app: pressing Home first would block the launch.
        startActivity(
            Intent(this, NightLockActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        )
        handler.postDelayed({ verifyNightScreen(over, shownBefore, isRetry) }, SCREEN_CHECK_MILLIS)
    }

    /**
     * A launch can be refused just after the user presses Home, so try twice
     * before treating the screen as one that cannot be shown.
     */
    private fun verifyNightScreen(over: String, shownBefore: Int, wasRetry: Boolean) {
        withActivePackage(evenIfOvertaken = true) { active ->
            screenRequested = false
            val guard = NightGuard.shared
            val now = SystemClock.elapsedRealtime()
            if (guard.isSuspended(now) || guard.isWeak(now)) return@withActivePackage
            guard.failOpen(now, ::logFailure) {
                // Overtaken or unreadable: judge the newest activity, else the one covered.
                // A home screen, or a page of ours no longer showing, may still read
                // as in front after it was left.
                val left = active == packageName && NightScreens.visible == 0 ||
                    active in SystemLookups.get(this).homes
                val stale = left && latestActivity != null && latestActivity != active
                val front = active?.takeUnless { stale } ?: latestActivity ?: over
                val situation = DeviceSignals.situation(this, FocusState.get(this), front)
                if (NightRules.decide(situation, DeviceSignals.apps(this)) == NightAction.SHOW_SCREEN) {
                    val appearedAndWasLeft = NightScreens.shown != shownBefore
                    if (appearedAndWasLeft || !wasRetry) {
                        showNightScreen(over, isRetry = !appearedAndWasLeft)
                    } else if (guard.screenFailed(now) == NightAction.LOCK) {
                        lockPhone(this)
                    }
                }
                true
            }
        }
    }

    private fun logFailure(error: RuntimeException) {
        Log.e(TAG, "Night Lock suspended after an error", error)
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        stopWatching()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        stopWatching()
        destroyed = true
        (queryExecutor as? ExecutorService)?.shutdown()
        super.onDestroy()
    }

    private fun stopWatching() {
        isConnected = false
        instance = null
        AppMonitorService.takeOver()
        screenRequested = false
        if (receiverRegistered) {
            unregisterReceiver(unlockReceiver)
            unregisterReceiver(screenOffReceiver)
            stopTiming()
            receiverRegistered = false
        }
        tickQueryPending = false
        screenReadPending = false
        windowQueryPending = false
        handler.removeCallbacksAndMessages(null)
    }

    companion object {
        private const val TICK_MILLIS = 1000L
        private const val RECHECK_MILLIS = 300L
        private const val FRESH_EVENT_MILLIS = 1000L
        private const val MAX_CACHED_ACTIVITIES = 500
        private const val SCREEN_CHECK_MILLIS = 1500L
        private const val GUARD_COOLDOWN_MILLIS = 1000L
        /** How often to look while limits exist, in case an opening sent no event. */
        private const val IDLE_LOOK_MILLIS = 2_000L
        private const val MARK_MILLIS = 10_000L
        /** About two seconds of further looks after an event. */
        private val RECHECK_AFTER_MILLIS = longArrayOf(300, 300, 500, 900)
        private const val TAG = "SeastoneAccessibility"

        private var instance: SeastoneAccessibilityService? = null

        /**
         * Turns the screen off and locks. The accessibility action keeps
         * fingerprint unlock; device admin is the fallback before Android 9.
         */
        fun lockPhone(context: Context) {
            val service = instance
            val locked = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && service != null &&
                service.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
            if (!locked && DeviceSignals.isAdmin(context)) {
                context.getSystemService(DevicePolicyManager::class.java).lockNow()
            }
        }

        /** True while the system has this service running in our process. */
        var isConnected = false
            private set

        fun isEnabled(context: Context): Boolean {
            val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as android.view.accessibility.AccessibilityManager
            val enabledServices = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            return enabledServices.any { it.resolveInfo.serviceInfo.packageName == context.packageName }
        }
    }
}
