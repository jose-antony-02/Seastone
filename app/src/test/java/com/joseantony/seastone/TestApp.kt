package com.joseantony.seastone

import android.app.Application
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/**
 * Robolectric uses this as the app in every test (see robolectric.properties).
 *
 * Compose keeps one dispatcher for the whole test process. If Robolectric throws
 * away the main queue while that dispatcher is waiting for a frame, it never
 * runs again and a later screen test hangs. So the queue is run out first.
 */
class TestApp : Application() {
    override fun onTerminate() {
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
        super.onTerminate()
    }
}
