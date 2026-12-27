package com.joseantony.seastone

import android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME
import android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import com.joseantony.seastone.data.AppDatabase
import com.joseantony.seastone.focus.FocusState
import com.joseantony.seastone.focus.NightGuard
import com.joseantony.seastone.focus.NightScreens
import com.joseantony.seastone.service.SeastoneAccessibilityService
import com.joseantony.seastone.ui.EmergencyOverrideActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import java.time.Duration

/** Night Lock through the real service and screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NightLockTest {
    @get:org.junit.Rule val compose = androidx.compose.ui.test.junit4.createEmptyComposeRule()

    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val application get() = shadowOf(RuntimeEnvironment.getApplication())
    private lateinit var controller: ServiceController<SeastoneAccessibilityService>
    private lateinit var service: SeastoneAccessibilityService

    @Before fun setUp() {
        AppDatabase::class.java.getDeclaredField("instance").apply { isAccessible = true; set(null, null) }
        AppDatabase.getInstance(context).addBlockedApp(GAME)
        NightGuard.shared = NightGuard()
        NightScreens.visible = 0
        controller = Robolectric.buildService(SeastoneAccessibilityService::class.java).create()
        controller.get().queryExecutor = java.util.concurrent.Executor { it.run() }
        service = controller.get()
        val state = FocusState.get(context)
        // Read through the app: only its code sees the test-controlled clock.
        val time = java.time.Instant.ofEpochMilli(com.joseantony.seastone.focus.TimeSource.System.now())
            .atZone(java.time.ZoneId.systemDefault()).toLocalTime()
        val now = time.hour * 60 + time.minute
        state.setNightSchedule((now + 1440 - 60) % 1440, (now + 60) % 1440)
        state.setNightEnabled(true)
    }

    @After fun tearDown() {
        controller.destroy()
    }

    private fun open(packageName: String) {
        @Suppress("DEPRECATION")
        val event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
        event.packageName = packageName
        service.onAccessibilityEvent(event)
    }

    private fun idle(millis: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))
    private fun startedScreen(): String? = application.nextStartedActivity?.component?.className
    private val actions get() = shadowOf(service).globalActionsPerformed

    /** The service needs to be "connected" for the screen to ask it to lock. */
    private fun connect() {
        val field = SeastoneAccessibilityService::class.java.getDeclaredField("instance")
        field.isAccessible = true
        field.set(null, service)
    }

    @Test fun anotherAppIsCoveredByTheNightScreenWithoutPressingHome() {
        open(GAME)
        assertEquals(NightLockActivity::class.java.name, startedScreen())
        assertTrue(actions.isEmpty())
        assertEquals(0, AppDatabase.getInstance(context).getTotalBlockedAttempts())
    }

    @Test fun settingsIsNotAllowed() {
        open("com.android.settings")
        assertEquals(NightLockActivity::class.java.name, startedScreen())
    }

    @Test fun dialerPartsAreAllowed() {
        open("com.android.phone")
        open("com.android.server.telecom")
        assertNull(startedScreen())
    }

    @Test fun nothingInterruptsACall() {
        context.getSystemService(AudioManager::class.java).mode = AudioManager.MODE_IN_COMMUNICATION
        open("some.voip.app")
        assertNull(startedScreen())
        assertTrue(actions.isEmpty())
    }

    @Test fun locksIfTheScreenDoesNotAppearThenSendsAppsHome() {
        connect()
        // The shadow never creates the activity, just like a refused launch.
        open(GAME)
        idle(1600)
        assertTrue("one refusal is retried, not punished", actions.isEmpty())
        idle(1500)
        assertEquals(listOf(GLOBAL_ACTION_LOCK_SCREEN), actions)
        // From now on the app is sent Home instead.
        open(GAME)
        idle(3100) // the second failure
        open(GAME)
        assertEquals(listOf(GLOBAL_ACTION_LOCK_SCREEN, GLOBAL_ACTION_HOME), actions.distinct())
        assertEquals(1, actions.count { it == GLOBAL_ACTION_LOCK_SCREEN })
    }

    @Test fun leavingTheScreenQuicklyIsNotCountedAsAFailure() {
        connect()
        repeat(3) {
            open(GAME)
            NightScreens.shown++ // it appeared, then the user pressed Home
            idle(1600)
            idle(1600)
            NightScreens.shown++
            idle(1600)
        }
        assertTrue(!NightGuard.shared.isWeak(android.os.SystemClock.elapsedRealtime()))
    }

    @Test fun overrideOpensOnlyTheEmergencyApps() {
        emergencyApps("com.maps")
        FocusState.get(context).startOverride()
        open("com.maps")
        assertNull(startedScreen())
        open("com.android.settings")
        assertEquals(NightLockActivity::class.java.name, startedScreen())
    }

    @Test fun theScreenLocksAfterTwentySecondsIdle() {
        connect()
        Robolectric.buildActivity(NightLockActivity::class.java).setup()
        idle(19_000)
        assertTrue(actions.isEmpty())
        idle(2_000)
        assertEquals(listOf(GLOBAL_ACTION_LOCK_SCREEN), actions)
    }

    @Test fun theScreenOffersCallingAndEmergencyAccess() {
        Robolectric.buildActivity(NightLockActivity::class.java).setup()
        compose.tap("btnNightCall")
        assertEquals(Intent.ACTION_DIAL, application.nextStartedActivity.action)
        compose.tap("btnNightEmergency")
        assertEquals(EmergencyOverrideActivity::class.java.name, startedScreen())
    }

    @Test fun theScreenStaysForEmergencyAccessAndDoesNotLock() {
        connect()
        val screen = Robolectric.buildActivity(NightLockActivity::class.java).setup().get()
        FocusState.get(context).startOverride()
        idle(25_000)
        assertTrue(!screen.isFinishing)
        assertTrue(actions.isEmpty())
    }

    private companion object {
        const val GAME = "com.game"
    }
}
