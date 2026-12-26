package com.joseantony.seastone.focus

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.joseantony.seastone.BlockActivity
import com.joseantony.seastone.data.AppDatabase

/** Lets one opening of an app through to the blocking action only once. */
class BlockGate(private val cooldownMillis: Long = 1500) {
    private var lastPackage: String? = null
    private var lastAt = 0L

    fun tryPass(packageName: String, now: Long): Boolean {
        if (packageName == lastPackage && now - lastAt in 0 until cooldownMillis) return false
        lastPackage = packageName
        lastAt = now
        return true
    }

    /** Something else is in front, so the next opening is a new one. */
    fun clear() {
        lastPackage = null
    }
}

object Blocker {
    private const val SYSTEM_UI = "com.android.systemui"
    // Android refuses background launches for about 500 ms after "Home".
    private const val BLOCK_SCREEN_DELAY = 700L
    private val gate = BlockGate()
    private val handler = Handler(Looper.getMainLooper())

    /** Windows that appear over an app without the user having left it. */
    fun isTransient(context: Context, packageName: String): Boolean =
        packageName == SYSTEM_UI || packageName in keyboards(context)

    fun keyboards(context: Context): Set<String> = SystemLookups.get(context).keyboards

    /** Emergency apps, which have launcher icons and must always open. */
    private val EMERGENCY = setOf("com.android.emergency", "com.google.android.apps.safetyhub")

    /**
     * Apps that can never be blocked, however the block list reads. The launcher
     * and keyboards are among them: blocking where "Home" leads would loop for ever.
     */
    fun neverBlocked(context: Context): Set<String> {
        val system = SystemLookups.get(context)
        return AppDatabase.getInstance(context).getAllowedApps() + system.keyboards + system.dialers +
            EMERGENCY + listOfNotNull(system.launcher, context.packageName, SYSTEM_UI)
    }

    /**
     * Whether [packageName] is closed now: sealed, inside its set times, or one
     * of the user's apps while the timer runs.
     */
    fun mustBlock(context: Context, state: FocusState, packageName: String): Boolean =
        (isSealed(context, packageName) || state.isBlockingNow() && isListed(context, packageName)) &&
            AppRules.decide(
                AppSituation(
                    alwaysOpen = isAlwaysOpen(context, packageName) || DeviceSignals.isSystemPart(packageName),
                    locked = true,
                    emergencyOpen = isOpenForEmergency(context, state, packageName)
                )
            ) == Verdict.LOCKED

    /** A seal that cannot be read counts as none: the app opens. */
    private fun isSealed(context: Context, packageName: String): Boolean = try {
        when (Seals.get(context).shut(packageName)?.why) {
            null -> false
            // Set times start by themselves, so like a limit they never cut off a call.
            Shut.Why.SET_TIMES -> !DeviceSignals.appCallOrRinging(context)
            else -> true
        }
    } catch (e: RuntimeException) {
        Log.e("Blocker", "Could not read the seal", e)
        false
    }

    /** One of the user's apps, which the timer closes. */
    private fun isListed(context: Context, packageName: String): Boolean =
        AppDatabase.getInstance(context).isAppBlocked(packageName) || hasLimit(context, packageName) ||
            try {
                !Seals.get(context).plan(packageName).isEmpty
            } catch (e: RuntimeException) {
                Log.e("Blocker", "Could not read the seal", e)
                false
            }

    /** Something is closed because of a seal, set times or the timer. */
    fun anythingShut(context: Context, state: FocusState): Boolean =
        state.isLocked() || try {
            Seals.get(context).anyShut()
        } catch (e: RuntimeException) {
            Log.e("Blocker", "Could not read the seals", e)
            false
        }

    /** The user's apps: picked, limited, sealed or with set times, and installed. */
    fun yourApps(context: Context): Set<String> {
        fun safely(read: () -> Set<String>): Set<String> = try {
            read()
        } catch (e: RuntimeException) {
            Log.e("Blocker", "Could not read the apps", e)
            emptySet()
        }
        val all = AppDatabase.getInstance(context).getBlockedApps() +
            safely { Limits.get(context).limitedApps() } + safely { Seals.get(context).apps() }
        return all.filter { name ->
            try {
                context.packageManager.getApplicationInfo(name, 0)
                true
            } catch (e: PackageManager.NameNotFoundException) {
                false
            }
        }.toSet()
    }

    /** What "Seal all" would still seal. */
    fun leftToSeal(context: Context): Set<String> = yourApps(context)
        .filter { canLimit(context, it) && !Seals.get(context).plan(it).sealedForGood }
        .toSet()

    /** A limit that cannot be read counts as none: the app opens. */
    private fun hasLimit(context: Context, packageName: String): Boolean = try {
        Limits.get(context).limitFor(packageName) != null
    } catch (e: RuntimeException) {
        Log.e("Blocker", "Could not read the limit", e)
        false
    }

    /** Apps that are always open cannot be given limits. */
    fun canLimit(context: Context, packageName: String): Boolean =
        packageName !in neverBlocked(context) && !DeviceSignals.isSystemPart(packageName)

    /**
     * What should happen now that [packageName] is in front, leaving Night Lock
     * aside. A fault in the limits lets the app open.
     */
    fun verdict(context: Context, state: FocusState, packageName: String): Verdict {
        if (mustBlock(context, state, packageName)) {
            // The first time a seal closes an app, first setup is over.
            if (isSealed(context, packageName)) Limits.get(context).finishSetup()
            return Verdict.LOCKED
        }
        return try {
            val limits = Limits.get(context)
            val limit = limits.limitFor(packageName) ?: return Verdict.ALLOW
            val seal = limits.sealOf(packageName)
            // The first time a limit closes an app, first setup is over.
            if (seal != null) limits.finishSetup()
            AppRules.decide(
                AppSituation(
                    alwaysOpen = !canLimit(context, packageName) || isRingingClock(context, packageName),
                    emergencyOpen = isOpenForEmergency(context, state, packageName),
                    seal = seal,
                    needsPause = limit.pause && !limits.isSameVisit(packageName),
                    appCall = DeviceSignals.appCallOrRinging(context)
                )
            )
        } catch (e: RuntimeException) {
            Log.e("Blocker", "Limit check failed", e)
            Verdict.ALLOW
        }
    }

    fun isAlwaysOpen(context: Context, packageName: String): Boolean =
        packageName in neverBlocked(context) || isRingingClock(context, packageName)

    fun isOpenForEmergency(context: Context, state: FocusState, packageName: String): Boolean =
        state.overrideEndsAt() != null && try {
            packageName in Limits.get(context).emergencyApps()
        } catch (e: RuntimeException) {
            Log.e("Blocker", "Could not read the Emergency apps", e)
            true // fail open
        }

    /** A ringing alarm can always be switched off. */
    private fun isRingingClock(context: Context, packageName: String): Boolean =
        packageName in DeviceSignals.clocks(context) && DeviceSignals.alarmRinging(context)

    fun userIsElsewhere() = gate.clear()

    fun block(
        context: Context,
        packageName: String,
        reason: Verdict = Verdict.LOCKED,
        goHome: () -> Unit
    ) {
        if (!gate.tryPass(packageName, SystemClock.elapsedRealtime())) return

        val appName = try {
            val info = context.packageManager.getApplicationInfo(packageName, 0)
            context.packageManager.getApplicationLabel(info).toString()
        } catch (e: PackageManager.NameNotFoundException) {
            packageName
        }
        AppDatabase.getInstance(context).recordBlockedAttempt(packageName, appName)

        // Leave the app first: that works even if the block screen is refused.
        goHome()
        handler.postDelayed({
            context.startActivity(
                Intent(context, BlockActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    .putExtra("blocked_package", packageName)
                    .putExtra("reason", reason.name)
            )
        }, BLOCK_SCREEN_DELAY)
    }
}
