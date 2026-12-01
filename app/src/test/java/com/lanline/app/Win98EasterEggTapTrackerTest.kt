package com.lanline.app

import com.lanline.app.domain.model.EasterEggTapOutcome
import com.lanline.app.domain.model.Win98EasterEggTapTracker
import org.junit.Assert.assertEquals
import org.junit.Test

class Win98EasterEggTapTrackerTest {

    @Test
    fun sevenQuickTaps_countsDownAndUnlocksOnSeventhTap() {
        var now = 1_000L
        val tracker = Win98EasterEggTapTracker(nowProvider = { now })

        assertEquals(EasterEggTapOutcome.Silent(1), tracker.registerTap(alreadyUnlocked = false))
        now += 200L
        assertEquals(EasterEggTapOutcome.Silent(2), tracker.registerTap(alreadyUnlocked = false))
        now += 200L
        assertEquals(EasterEggTapOutcome.Silent(3), tracker.registerTap(alreadyUnlocked = false))
        now += 200L
        assertEquals(EasterEggTapOutcome.Countdown(3), tracker.registerTap(alreadyUnlocked = false))
        now += 200L
        assertEquals(EasterEggTapOutcome.Countdown(2), tracker.registerTap(alreadyUnlocked = false))
        now += 200L
        assertEquals(EasterEggTapOutcome.Countdown(1), tracker.registerTap(alreadyUnlocked = false))
        now += 200L
        assertEquals(EasterEggTapOutcome.Unlocked, tracker.registerTap(alreadyUnlocked = false))
    }

    @Test
    fun inactivityWindow_resetsTapCountCleanly() {
        var now = 1_000L
        val tracker = Win98EasterEggTapTracker(resetWindowMs = 2_500L, nowProvider = { now })

        repeat(4) {
            tracker.registerTap(alreadyUnlocked = false)
            now += 150L
        }
        now += 5_000L
        assertEquals(EasterEggTapOutcome.Silent(1), tracker.registerTap(alreadyUnlocked = false))
    }

    @Test
    fun alreadyUnlocked_returnsAlreadyUnlockedWithoutCountdown() {
        val tracker = Win98EasterEggTapTracker()
        assertEquals(EasterEggTapOutcome.AlreadyUnlocked, tracker.registerTap(alreadyUnlocked = true))
    }
}
