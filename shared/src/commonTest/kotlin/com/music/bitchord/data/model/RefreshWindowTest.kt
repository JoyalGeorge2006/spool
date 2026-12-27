package com.music.bitchord.data.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The cache contract in one place: the key it was recorded for, how long the
 * answer stands, and the one event that always makes it wrong.
 */
class RefreshWindowTest {

    private val fifteenMinutes = 15L * 60 * 1000

    @Test
    fun freshRightAfterRecording() {
        val window = RefreshWindow(fifteenMinutes)
        window.record("joyal", now = 1_000)

        assertTrue(window.isFresh("joyal", now = 1_000))
        assertTrue(window.isFresh("joyal", now = 1_000 + fifteenMinutes))
    }

    @Test
    fun staleOnceTheWindowHasPassed() {
        val window = RefreshWindow(fifteenMinutes)
        window.record("joyal", now = 1_000)

        assertFalse(window.isFresh("joyal", now = 1_001 + fifteenMinutes))
    }

    @Test
    fun aDifferentListenerIsNeverFresh() {
        val window = RefreshWindow(fifteenMinutes)
        window.record("joyal", now = 1_000)

        assertFalse(window.isFresh("someone-else", now = 1_000))
    }

    @Test
    fun invalidateForgetsTheWork() {
        val window = RefreshWindow(fifteenMinutes)
        window.record("joyal", now = 1_000)
        window.invalidate()

        assertFalse(window.isFresh("joyal", now = 1_000))
    }

    @Test
    fun aClockThatWentBackwardsIsNotFresh() {
        // A device whose clock was corrected between the two reads must not be
        // told its cache is good for longer than the window.
        val window = RefreshWindow(fifteenMinutes)
        window.record("joyal", now = 5_000_000)

        assertFalse(window.isFresh("joyal", now = 1_000))
    }
}
