package com.joseantony.seastone

import androidx.compose.ui.test.onNodeWithText
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import com.joseantony.seastone.data.AppDatabase
import com.joseantony.seastone.focus.Blocker
import com.joseantony.seastone.focus.DefaultEmergencyApps
import com.joseantony.seastone.focus.FocusState
import com.joseantony.seastone.focus.Limits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Emergency access opens only the Emergency apps, three times a day. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EmergencyRulesTest {
    @get:org.junit.Rule val compose = androidx.compose.ui.test.junit4.createEmptyComposeRule()

    private lateinit var database: AppDatabase
    private val state get() = FocusState.get(app)

    @Before fun setUp() {
        database = freshDatabase()
        state.setProtection(false)
        database.setBlockedApps(setOf("com.maps", "com.game"))
        emergencyApps("com.maps")
    }

    private fun blocked(name: String) = Blocker.mustBlock(app, state, name)

    @Test fun onlyEmergencyAppsOpenDuringFocusOrASession() {
        sealAll()
        assertTrue(blocked("com.maps"))
        assertTrue(state.startOverride())
        assertFalse(blocked("com.maps"))
        assertTrue(blocked("com.game"))
        advance(31)
        assertTrue(blocked("com.maps"))
    }

    @Test fun threeTimesADayAndNotWhileAlreadyOpen() {
        sealAll()
        assertTrue(state.startOverride())
        assertFalse(state.startOverride())
        assertEquals(2, Limits.get(app).emergencyUsesLeft())
        repeat(2) {
            advance(31)
            assertTrue(state.startOverride())
        }
        advance(31)
        assertFalse(state.startOverride())
        assertFalse("the dialer is never blocked", blocked("com.android.dialer"))
    }

    @Test fun thereIsNothingToOpenWhenNothingIsLocked() {
        assertFalse(state.canUseEmergency())
        assertFalse(state.startOverride())
        assertEquals(3, Limits.get(app).emergencyUsesLeft())
    }

    @Test fun startingALockEndsFirstSetup() {
        assertFalse(Limits.get(app).setupFinished)
        state.startSession(5)
        assertTrue(Limits.get(app).setupFinished)
        advance(6)
        Limits.get(app).addEmergencyApp("com.game")
        assertFalse("com.game" in Limits.get(app).emergencyApps())
    }

    private fun handles(name: String, filter: IntentFilter) {
        val activity = ComponentName(name, "$name.Main")
        val pm = shadowOf(app.packageManager)
        pm.addActivityIfNotPresent(activity)
        filter.addCategory(Intent.CATEGORY_DEFAULT)
        pm.addIntentFilterForActivity(activity, filter)
    }

    private fun launchesAs(name: String, category: String) =
        handles(name, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(category) })

    @Test fun theStartingListIsGalleryEmailAndMapsButNoBrowser() {
        launchesAs("com.photos", Intent.CATEGORY_APP_GALLERY)
        launchesAs("com.mail", Intent.CATEGORY_APP_EMAIL)
        launchesAs("com.web", Intent.CATEGORY_APP_MAPS) // a browser that also claims maps
        handles("com.web", IntentFilter(Intent.ACTION_VIEW).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            addDataScheme("https")
        })
        val found = DefaultEmergencyApps.find(app)
        assertTrue(found.toString(), found.containsAll(listOf("com.photos", "com.mail")))
        assertFalse("com.web" in found)
    }

    @Test fun thePageNamesOnlyWhatIsShutNow() {
        install("com.maps", "Maps")
        install("com.game", "Games")
        install("com.open", "Notes")
        install("com.android.contacts", "Contacts")
        database.setBlockedApps(setOf("com.maps", "com.game", "com.open", "com.android.contacts"))
        com.joseantony.seastone.focus.Seals.get(app).seal("com.game")
        val page = org.robolectric.Robolectric
            .buildActivity(com.joseantony.seastone.ui.EmergencyOverrideActivity::class.java).setup().get()
        compose.onNodeWithText("Stays sealed: Games.").assertExists()
        page.finish()
    }
}

