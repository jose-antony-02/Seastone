package com.joseantony.seastone.focus

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TamperRulesTest {
    private val us = Identity(
        label = "Seastone",
        accessibilityDescription = "our long accessibility text",
        adminDescription = "our long admin text",
        actionWords = setOf("Force stop", "Uninstall", "Beenden erzwingen"),
        adminActive = true
    )

    private fun hit(packageName: String, className: String, vararg texts: String, who: Identity = us) =
        TamperRules.disablesUs(ScreenInfo(packageName, className, texts.toList()), who)

    private val settings = "com.android.settings"
    private val sub = "com.android.settings.SubSettings"
    private val installer = "com.google.android.packageinstaller"

    @Test fun ourAccessibilityPage() {
        assertTrue(hit(settings, sub, "Use Seastone", "our long accessibility text"))
    }

    @Test fun ourDeviceAdminPageOnlyWhileAdminIsOn() {
        val admin = "com.android.settings.applications.specialaccess.deviceadmin.DeviceAdminAdd"
        assertTrue(hit(settings, admin, "Seastone"))
        assertTrue(hit(settings, sub, "our long admin text"))
        assertFalse(hit(settings, admin, "Seastone", who = us.copy(adminActive = false)))
        assertFalse(hit(settings, admin, "Another admin app"))
    }

    @Test fun ourAppInfoPageInAnyLanguageTheWordsAreKnown() {
        assertTrue(hit(settings, sub, "Seastone", "Force stop"))
        assertTrue(hit(settings, sub, "Seastone", "Beenden erzwingen"))
        assertFalse(hit(settings, sub, "Some other app", "Force stop"))
    }

    @Test fun listsThatOnlyNameUsAreAllowed() {
        assertFalse(hit(settings, sub, "Apps", "Seastone", "Camera"))
        assertFalse(hit(settings, sub, "Accessibility", "TalkBack", "Seastone", "On"))
    }

    @Test fun uninstallingUsButNotUpdatingUsOrRemovingOtherApps() {
        val uninstall = "com.android.packageinstaller.UninstallerActivity"
        assertTrue(hit(installer, uninstall, "Do you want to uninstall Seastone?"))
        assertFalse(hit(installer, uninstall, "Do you want to uninstall this app?", "Camera"))
        assertFalse(hit(installer, "com.android.packageinstaller.PackageInstallerActivity", "Seastone"))
    }

    @Test fun otherAppsAreNeverCandidates() {
        assertFalse(TamperRules.isCandidate("com.android.phone"))
        assertFalse(TamperRules.isCandidate("com.google.android.apps.safetyhub"))
        assertFalse(hit("com.some.app", sub, "our long accessibility text"))
    }
}
