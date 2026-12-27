package com.joseantony.seastone

import android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME
import android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.joseantony.seastone.focus.FocusState
import com.joseantony.seastone.focus.ScreenInfo
import com.joseantony.seastone.service.SeastoneAccessibilityService
import com.joseantony.seastone.ui.EmergencyOverrideActivity
import com.joseantony.seastone.ui.NightSealActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config

/**
 * Emergency access during Night seal, with the service and the night screen
 * running together, as on a phone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NightEmergencyTest {
    @get:org.junit.Rule val compose = createEmptyComposeRule()

    private val state get() = FocusState.get(app)
    private lateinit var watcher: ServiceController<SeastoneAccessibilityService>
    private val service get() = watcher.get()

    /** The package of the window on top. */
    private var front = PHONE
    private var screen: ActivityController<NightLockActivity>? = null
    private var shown = false

    /** What else is on the screen: split, floating or picture-in-picture. */
    private var windows: List<SeastoneAccessibilityService.AppWindow>? = null

    /** When true Android refuses to show the night screen. */
    private var refused = false

    /** How often the service asked for the night screen. */
    private var launches = 0
    private val homes get() = shadowOf(service).globalActionsPerformed.count { it == GLOBAL_ACTION_HOME }
    private val locks get() = shadowOf(service).globalActionsPerformed.count { it == GLOBAL_ACTION_LOCK_SCREEN }

    @Before fun setUp() {
        freshDatabase()
        state.setProtection(false)
        installApp("com.maps", system = false, icon = true)
        installApp("com.game", system = false, icon = true)
        installApp("com.android.settings", system = true, icon = true)
        installApp(PICKER, system = true, icon = false)
        installApp("com.sly", system = false, icon = false)
        emergencyApps("com.maps")
        watcher = Robolectric.buildService(SeastoneAccessibilityService::class.java).create()
        service.queryExecutor = java.util.concurrent.Executor { it.run() }
        service.readActivePackage = { front }
        service.readWindows = { windows }
        installApp(LAUNCHER, system = true, icon = false, home = true)
        installApp(MAKER_HOME, system = true, icon = false, home = true)
        installApp("com.android.chrome", system = true, icon = true)
        // Connected, so that it can lock the screen.
        SeastoneAccessibilityService::class.java.getDeclaredField("instance")
            .apply { isAccessible = true }.set(null, service)
        state.setNightSchedule(minuteFromNow(-60), minuteFromNow(60))
        state.setNightEnabled(true)
        while (shadowOf(app).nextStartedActivity != null) Unit
        // The once a second look, which connecting would start.
        val tick = SeastoneAccessibilityService::class.java.getDeclaredField("tick")
            .apply { isAccessible = true }.get(service) as Runnable
        tick.run()
    }

    @After fun tearDown() {
        screen?.let { if (shown) it.pause().stop() }
        watcher.destroy()
    }

    private fun installApp(name: String, system: Boolean, icon: Boolean, home: Boolean = false) {
        val manager = shadowOf(app.packageManager)
        manager.installPackage(PackageInfo().also { info ->
            info.packageName = name
            info.applicationInfo = ApplicationInfo().also {
                it.packageName = name
                it.nonLocalizedLabel = name
                it.flags = if (system) ApplicationInfo.FLAG_SYSTEM else 0
            }
        })
        if (home) addHome(name)
        if (icon) {
            val main = ComponentName(name, "$name.Main")
            manager.addActivityIfNotPresent(main)
            manager.addIntentFilterForActivity(
                main, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
            )
        }
    }

    private fun addHome(name: String) {
        val manager = shadowOf(app.packageManager)
        val main = ComponentName(name, "$name.Home")
        manager.addActivityIfNotPresent(main)
        manager.addIntentFilterForActivity(
            main, IntentFilter(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                addCategory(Intent.CATEGORY_DEFAULT)
            }
        )
    }

    private fun event(packageName: String, className: String? = null, age: Long = 0) {
        @Suppress("DEPRECATION")
        val event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
        event.packageName = packageName
        event.className = className
        event.eventTime = SystemClock.uptimeMillis() - age
        service.onAccessibilityEvent(event)
    }

    private fun showScreen() {
        val current = screen
        when {
            current == null || current.get().isFinishing ->
                screen = Robolectric.buildActivity(NightLockActivity::class.java).setup().visible()
            !shown -> current.restart().start().resume().visible()
        }
        shown = true
        front = app.packageName
    }

    private fun hideScreen() {
        if (shown) screen?.pause()?.stop()
        shown = false
    }

    /** The user brings [packageName] to the front. */
    private fun open(packageName: String, className: String? = null) {
        front = packageName
        event(packageName, className)
        if (packageName != app.packageName) hideScreen()
    }

    /** Time passes, and what the service asks for happens. */
    private fun run(seconds: Int) {
        repeat(seconds * 2) {
            idle(500)
            while (true) {
                val next = shadowOf(app).nextStartedActivity ?: break
                if (next.component?.className == NightLockActivity::class.java.name) {
                    launches++
                    if (!refused) showScreen()
                }
            }
        }
    }

    private val page get() = screen!!.get()

    private fun emergencyPageShows() = compose.onNodeWithTag("tvNightEmergencyTitle").assertExists()

    @Test fun aForbiddenAppBringsThePageOnceAndItStays() {
        state.startOverride()
        open("com.game")
        run(12)
        assertEquals(1, launches)
        assertFalse(page.isFinishing)
        emergencyPageShows()
    }

    @Test fun seastonesOwnPagesLeadToThePageOnce() {
        state.startOverride()
        open(app.packageName, NightSealActivity::class.java.name)
        run(12)
        assertEquals(1, launches)
        assertFalse(page.isFinishing)
    }

    @Test fun anAllowedAppIsLeftAlone() {
        state.startOverride()
        open("com.maps")
        run(12)
        assertEquals(0, launches)
    }

    @Test fun aSystemHelperWithoutAnIconIsAllowed() {
        state.startOverride()
        open(PICKER)
        run(12)
        assertEquals(0, launches)
    }

    @Test fun theHelperIsShutWithoutEmergencyAccess() {
        open(PICKER)
        run(2)
        assertEquals(1, launches)
    }

    @Test fun anotherAppWithoutAnIconStaysShut() {
        state.startOverride()
        open("com.sly")
        run(12)
        assertEquals(1, launches)
    }

    @Test fun settingsStaysShut() {
        state.startOverride()
        open("com.android.settings")
        run(12)
        assertEquals(1, launches)
    }

    @Test fun protectionStillGuardsAHelperScreen() {
        state.setProtection(true)
        state.startOverride()
        service.readScreen = { packageName, className ->
            ScreenInfo(packageName, "$className.UninstallerActivity", listOf("Seastone", "Uninstall"))
        }
        installApp("com.google.android.packageinstaller", system = true, icon = false)
        open("com.google.android.packageinstaller")
        run(3)
        assertTrue(homes > 0)
    }

    @Test fun whenEmergencyEndsOverAnAllowedAppTheNightScreenComes() {
        state.startOverride(1)
        open("com.maps")
        run(5)
        assertEquals(0, launches)
        advance(2)
        run(5)
        assertEquals(1, launches)
        compose.onNodeWithTag("btnNightLockPhone").assertExists()
    }

    @Test fun whenEmergencyEndsOnThePageItTurnsIntoTheNightScreenAndLocks() {
        state.startOverride(1)
        open("com.game")
        run(25)
        assertEquals("no locking on the Emergency page", 0, locks)
        emergencyPageShows()
        advance(1)
        run(3)
        assertFalse(page.isFinishing)
        compose.onNodeWithTag("tvNightEmergencyTitle").assertDoesNotExist()
        compose.onNodeWithTag("btnNightLockPhone").assertExists()
        run(20)
        assertEquals(1, locks)
        assertEquals(1, launches)
    }

    @Test fun whenTheNightEndsThePageCloses() {
        state.startOverride(180)
        open("com.game")
        run(2)
        advance(61)
        run(3)
        assertTrue(page.isFinishing)
    }

    @Test fun tappingAStoneOpensThatApp() {
        state.startOverride()
        showScreen()
        run(1)
        compose.tap("emergency:com.maps")
        assertEquals("com.maps", shadowOf(app).nextStartedActivity.component?.packageName)
    }

    @Test fun openingTheAppsAtNightLandsOnThePage() {
        val asked = Robolectric.buildActivity(EmergencyOverrideActivity::class.java).setup().get()
        while (shadowOf(app).nextStartedActivity != null) Unit
        asked.javaClass.getDeclaredMethod("performEmergencyOverride")
            .apply { isAccessible = true }.invoke(asked)
        assertEquals(
            NightLockActivity::class.java.name, shadowOf(app).nextStartedActivity?.component?.className
        )
    }

    @Test fun anOldEventFromSeastoneDoesNotCoverAnAllowedApp() {
        state.startOverride()
        showScreen()
        run(1)
        open("com.maps")
        // The page's own event, delivered late, while the window cannot be read.
        service.readActivePackage = { null }
        event(app.packageName, NightLockActivity::class.java.name, age = 3_000)
        event(app.packageName, NightLockActivity::class.java.name)
        service.readActivePackage = { front }
        run(5)
        assertEquals(0, launches)
    }

    /** The Home button, on a phone with that launcher. */
    private fun pressHome(launcher: String = LAUNCHER) = open(launcher, "$launcher.Home")

    private fun beside(active: String, other: String) {
        windows = listOf(
            SeastoneAccessibilityService.AppWindow(active, true),
            SeastoneAccessibilityService.AppWindow(other, false)
        )
    }

    @Test fun theLauncherIsShutDuringEmergencyAccess() {
        state.startOverride()
        pressHome()
        run(3)
        assertEquals(1, launches)
        emergencyPageShows()
    }

    @Test fun aSecondHomeAppIsShutToo() {
        state.startOverride()
        pressHome(MAKER_HOME)
        run(3)
        assertEquals(1, launches)
    }

    @Test fun pressingHomeAgainAndAgainAlwaysEndsOnThePage() {
        state.startOverride()
        repeat(8) {
            pressHome()
            run(2)
            assertEquals(app.packageName, front)
        }
        assertFalse(page.isFinishing)
        assertEquals(0, locks)
        open("com.game")
        run(2)
        assertEquals(app.packageName, front)
    }

    @Test fun leavingAnEmergencyAppLandsOnThePage() {
        state.startOverride()
        open("com.maps")
        run(3)
        assertEquals(0, launches)
        pressHome()
        run(3)
        assertEquals(1, launches)
        emergencyPageShows()
    }

    @Test fun aLateLauncherEventLeavesTheAppJustOpenedAlone() {
        state.startOverride()
        showScreen()
        run(1)
        compose.tap("emergency:com.maps")
        open("com.maps")
        event(LAUNCHER, "$LAUNCHER.Home")
        run(5)
        assertEquals(0, launches)
    }

    @Test fun homeDuringTheWaitOpensNothing() {
        val wait = Robolectric.buildActivity(EmergencyOverrideActivity::class.java).setup()
        while (shadowOf(app).nextStartedActivity != null) Unit
        wait.pause().stop()
        pressHome()
        run(70)
        assertEquals(null, state.overrideEndsAt())
        assertEquals(app.packageName, front)
    }

    @Test fun aStrangerBesideAnAllowedAppIsShut() {
        state.startOverride()
        open("com.maps")
        beside("com.maps", "com.game")
        run(2)
        // The page covers both halves, and they are gone.
        windows = null
        run(4)
        assertEquals(1, launches)
        assertEquals(0, homes)
    }

    @Test fun aFloatingAppWithoutEmergencyIsShutToo() {
        showScreen()
        beside(app.packageName, "com.game")
        run(4)
        assertTrue(homes > 0)
    }

    @Test fun aPictureThatStaysOnTopLocksThePhone() {
        state.startOverride()
        showScreen()
        beside(app.packageName, "com.game")
        run(8)
        assertTrue(homes > 0)
        assertTrue(locks > 0)
        run(52)
        assertTrue("never a lock loop", locks <= 4)
    }

    @Test fun aWindowSeenOnlyOnceIsIgnored() {
        state.startOverride()
        open("com.maps")
        beside("com.maps", "com.game")
        run(1)
        windows = null
        run(5)
        assertEquals(0, launches)
    }

    @Test fun anAllowedAppInASecondWindowIsLeftAlone() {
        state.startOverride()
        emergencyApps("com.maps", "com.game")
        open("com.maps")
        beside("com.maps", "com.game")
        run(5)
        beside("com.maps", PICKER)
        run(5)
        assertEquals(0, launches)
        assertEquals(0, homes)
    }

    @Test fun aCallInASecondWindowIsLeftAlone() {
        app.getSystemService(android.media.AudioManager::class.java).mode =
            android.media.AudioManager.MODE_IN_COMMUNICATION
        beside("com.android.phone", "com.game")
        run(5)
        assertEquals(0, launches)
        assertEquals(0, homes)
    }

    @Test fun windowsThatCannotBeReadChangeNothing() {
        service.readWindows = { throw IllegalStateException("no windows") }
        state.startOverride()
        open("com.maps")
        run(5)
        assertEquals(0, launches)
        open("com.game")
        run(5)
        assertEquals(1, launches)
    }

    @Test fun aNightScreenThatCannotBeShownLeavesAWeakerGuard() {
        refused = true
        open("com.game")
        run(8)
        val asked = launches
        val sentHome = homes
        pressHome()
        open("com.android.phone")
        run(3)
        assertEquals("home and phone stay usable", sentHome, homes)
        open("com.android.chrome")
        run(1)
        assertTrue(homes > sentHome)
        assertEquals("no more launches", asked, launches)
        assertTrue(locks <= 4)
    }

    @Test fun theWeakerGuardEndsAfterTenMinutes() {
        refused = true
        open("com.game")
        run(8)
        advance(11)
        refused = false
        val asked = launches
        open("com.android.chrome")
        run(3)
        assertEquals(asked + 1, launches)
    }

    private var closings = 0

    /** [packageName] in a small video window over [active]. */
    private fun video(active: String, packageName: String = "com.game", dismiss: () -> Boolean = { false }) {
        windows = listOf(
            SeastoneAccessibilityService.AppWindow(active, true),
            SeastoneAccessibilityService.AppWindow(packageName, false, true) { closings++; dismiss() }
        )
    }

    private fun onlyWindow(active: String) {
        windows = listOf(SeastoneAccessibilityService.AppWindow(active, true))
    }

    @Test fun aVideoWindowIsClosedAtOnce() {
        state.startOverride()
        showScreen()
        video(app.packageName) { onlyWindow(app.packageName); true }
        run(10)
        assertEquals(1, closings)
        assertEquals(0, homes)
        assertEquals(0, locks)
    }

    @Test fun aVideoThatIsTheActiveWindowIsClosedToo() {
        state.startOverride()
        showScreen()
        windows = listOf(
            SeastoneAccessibilityService.AppWindow("com.game", true, true) {
                closings++
                windows = null
                true
            }
        )
        run(5)
        assertEquals(1, closings)
        assertEquals(0, locks)
    }

    @Test fun aVideoThatWillNotCloseLocksOnlyOnce() {
        state.startOverride()
        showScreen()
        video(app.packageName)
        run(90)
        assertTrue(closings > 0)
        assertTrue(homes > 0)
        assertEquals(1, locks)
        assertFalse(page.isFinishing)
    }

    @Test fun aVideoThatComesBackLaterCanLockAgain() {
        state.startOverride()
        showScreen()
        video(app.packageName)
        run(20)
        onlyWindow(app.packageName)
        run(5)
        video(app.packageName)
        run(20)
        assertEquals(2, locks)
    }

    @Test fun anAllowedAppsVideoIsLeftAlone() {
        state.startOverride()
        showScreen()
        video(app.packageName, "com.maps")
        run(10)
        assertEquals(0, closings)
        assertEquals(0, homes)
        assertEquals(0, locks)
    }

    @Test fun aFailureWhileClosingDoesNotStopTheGuard() {
        state.startOverride()
        showScreen()
        video(app.packageName) { throw IllegalStateException("gone") }
        run(20)
        assertEquals(1, locks)
        windows = null
        open("com.game")
        run(3)
        assertEquals(app.packageName, front)
    }

    @Test fun thePhoneAppStaysInFrontBesideAVideo() {
        open(PHONE)
        video(PHONE)
        run(30)
        assertTrue(closings > 0)
        assertEquals(0, launches)
        assertEquals(0, homes)
        assertEquals(0, locks)
    }

    @Test fun thePhoneAppStaysInFrontBesideAFloatingWindowUntilThatIsTouched() {
        open(PHONE)
        beside(PHONE, "com.game")
        run(30)
        assertEquals(0, launches)
        assertEquals(0, homes)
        assertEquals(0, locks)
        beside("com.game", PHONE)
        open("com.game")
        run(2)
        assertEquals(1, launches)
    }

    @Test fun thePhoneAppStaysWhenNoWindowIsTheActiveOne() {
        open(PHONE)
        // The notification shade is down: neither half is in use.
        windows = listOf(
            SeastoneAccessibilityService.AppWindow(PHONE, false),
            SeastoneAccessibilityService.AppWindow("com.game", false)
        )
        front = "com.android.systemui"
        run(10)
        assertEquals(0, launches)
        assertEquals(0, homes)
    }

    private companion object {
        const val PHONE = "com.android.phone"
        const val LAUNCHER = "com.launcher"
        const val MAKER_HOME = "com.maker.home"
        const val PICKER = "com.google.android.providers.media.module"
    }
}
