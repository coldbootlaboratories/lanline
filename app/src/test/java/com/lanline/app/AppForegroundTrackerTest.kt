package com.lanline.app

import com.lanline.app.service.ForegroundStateCounter
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppForegroundTrackerTest {

    @Test
    fun tracksSimpleForegroundAndBackgroundTransitions() {
        val counter = ForegroundStateCounter()
        assertFalse(counter.isInForeground.value)

        counter.onActivityStarted()
        assertTrue(counter.isInForeground.value)

        counter.onActivityStopped(isChangingConfigurations = false)
        assertFalse(counter.isInForeground.value)
    }

    @Test
    fun staysInForegroundAcrossConfigurationChangeRotation() {
        val counter = ForegroundStateCounter()
        counter.onActivityStarted()
        assertTrue(counter.isInForeground.value)

        // Rotation: old activity stops with changingConfigurations=true, new activity starts
        counter.onActivityStopped(isChangingConfigurations = true)
        assertTrue(counter.isInForeground.value)

        counter.onActivityStarted()
        assertTrue(counter.isInForeground.value)

        // Now user genuinely backgrounds the app
        counter.onActivityStopped(isChangingConfigurations = false)
        assertFalse(counter.isInForeground.value)
    }

    @Test
    fun neverGoesNegativeOnExtraStops() {
        val counter = ForegroundStateCounter()
        counter.onActivityStopped(isChangingConfigurations = false)
        assertFalse(counter.isInForeground.value)

        counter.onActivityStarted()
        assertTrue(counter.isInForeground.value)
    }
}
