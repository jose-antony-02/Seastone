package com.joseantony.seastone.focus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NightRulesTest {
    private val apps = NightApps(
        ownPackage = "com.joseantony.seastone",
        alwaysAllowed = setOf("dialer", "com.android.systemui", "keyboard"),
        clocks = setOf("clock")
    )

    private fun decide(foreground: String?, change: NightSituation.() -> NightSituation = { this }) =
        NightRules.decide(NightSituation(true, foreground).change(), apps)

    @Test fun otherAppsTheLauncherAndSettingsLeadBack() {
        listOf("game", "launcher", "com.android.settings").forEach {
            assertEquals(it, NightAction.SHOW_SCREEN, decide(it))
        }
    }

    @Test fun essentialAppsAreAllowed() {
        listOf("dialer", "com.android.systemui", "keyboard", null).forEach {
            assertEquals(NightAction.ALLOW, decide(it))
        }
    }

    @Test fun ownScreensOnlyWhenTheyAreTheNightOnes() {
        assertEquals(NightAction.SHOW_SCREEN, decide("com.joseantony.seastone"))
        assertEquals(NightAction.ALLOW, decide("com.joseantony.seastone") { copy(ownScreenVisible = true) })
    }

    @Test fun nothingHappensDuringACallOrBehindTheLockScreen() {
        assertEquals(NightAction.ALLOW, decide("voip") { copy(callInProgress = true) })
        assertEquals(NightAction.ALLOW, decide("game") { copy(keyguardLocked = true) })
        assertEquals(NightAction.ALLOW, decide("game") { copy(interactive = false) })
        assertEquals(NightAction.ALLOW, decide("game") { copy(userUnlocked = false) })
        assertEquals(NightAction.ALLOW, decide("game") { copy(nightBlocking = false) })
    }

    @Test fun clockAppsOnlyWhileAnAlarmRings() {
        assertEquals(NightAction.SHOW_SCREEN, decide("clock"))
        assertEquals(NightAction.ALLOW, decide("clock") { copy(alarmRinging = true) })
        assertEquals(NightAction.SHOW_SCREEN, decide("game") { copy(alarmRinging = true) })
    }

    @Test fun automaticLockingIsRateLimited() {
        val guard = NightGuard()
        repeat(NightGuard.MAX_LOCKS_PER_MINUTE) { assertTrue(guard.tryLock(1000L + it)) }
        assertFalse(guard.tryLock(2000))
        assertTrue(guard.tryLock(62_000))
    }

    @Test fun aScreenThatKeepsFailingLeavesAWeakerGuardNotNone() {
        val guard = NightGuard()
        assertEquals(NightAction.LOCK, guard.screenFailed(1000))
        assertEquals(NightAction.ALLOW, guard.screenFailed(30_000))
        assertTrue(guard.isWeak(31_000))
        assertFalse(guard.isSuspended(31_000))
        assertFalse(guard.isWeak(30_000 + NightGuard.SUSPEND_MILLIS))
    }

    @Test fun aShownScreenResetsTheFailureCount() {
        val guard = NightGuard()
        guard.screenFailed(1000)
        guard.screenShown()
        assertEquals(NightAction.LOCK, guard.screenFailed(2000))
    }

    @Test fun anUnexpectedErrorFailsOpen() {
        val guard = NightGuard()
        assertFalse(guard.failOpen(1000) { error("boom") })
        assertTrue(guard.isSuspended(2000))
    }

    @Test fun anAlarmCountsAsRingingAfterItsTime() {
        val watch = AlarmWatch()
        watch.update(1_000, 5_000)
        assertFalse(watch.ringing(1_000))
        watch.update(6_000, 90_000_000)
        assertTrue(watch.ringing(6_000))
        assertFalse(watch.ringing(5_000 + AlarmWatch.RINGING_MILLIS + 1))
    }

    @Test fun aCancelledAlarmNeverRings() {
        val watch = AlarmWatch()
        watch.update(1_000, 5_000)
        watch.update(2_000, null)
        watch.update(6_000, null)
        assertFalse(watch.ringing(6_000))
    }

    @Test fun emergencyAccessAddsOnlyTheEmergencyApps() {
        val apps = NightApps("me", setOf("dialer"), emptySet(), emergencyOpen = setOf("maps"))
        fun decide(name: String, access: Boolean) = NightRules.decide(
            NightSituation(nightBlocking = true, foreground = name, emergencyAccess = access), apps
        )
        assertEquals(NightAction.ALLOW, decide("maps", true))
        assertEquals(NightAction.SHOW_SCREEN, decide("launcher", true))
        assertEquals(NightAction.ALLOW, decide("dialer", true))
        assertEquals("newly installed", NightAction.SHOW_SCREEN, decide("new.app", true))
        assertEquals(NightAction.SHOW_SCREEN, decide("maps", false))
        assertEquals(NightAction.SHOW_SCREEN, decide("launcher", false))
    }

    @Test fun aHelperIsASystemAppWithNoIcon() {
        assertEquals(true, NightRules.isHelper(systemApp = true, hasIcon = false))
        assertEquals(false, NightRules.isHelper(systemApp = true, hasIcon = true))
        assertEquals(false, NightRules.isHelper(systemApp = false, hasIcon = false))
        assertEquals(false, NightRules.isHelper(systemApp = false, hasIcon = true))
        assertEquals(false, NightRules.isHelper(systemApp = true, hasIcon = false, isHome = true))
    }

    @Test fun helpersOpenOnlyDuringEmergencyAccess() {
        val apps = NightApps("us", emptySet(), emptySet(), isHelper = { it == "picker" })
        fun decide(emergency: Boolean) =
            NightRules.decide(NightSituation(true, "picker", emergencyAccess = emergency), apps)
        assertEquals(NightAction.ALLOW, decide(true))
        assertEquals(NightAction.SHOW_SCREEN, decide(false))
    }
}

