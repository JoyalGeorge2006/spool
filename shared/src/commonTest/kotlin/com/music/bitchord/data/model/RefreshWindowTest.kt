package com.music.bitchord.data.model

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The cache contract in one place: the key it was recorded for, and how long
 * the answer is allowed to stand.
 */
class RefreshWindowTest {

    private val tenMinutes = 10L * 60 * 1000

    @Test
    fun freshRightAfterRecording() {
        val window = RefreshWindow(tenMinutes)
        window.record("joyal", now = 1_000)

        assertTrue(window.isFresh("joyal", now = 1_000))
        assertTrue(window.isFresh("joyal", now = 1_000 + tenMinutes))
    }

    @Test
    fun staleOnceTheWindowHasPassed() {
        val window = RefreshWindow(tenMinutes)
        window.record("joyal", now = 1_000)

        assertFalse(window.isFresh("joyal", now = 1_001 + tenMinutes))
    }

    @Test
    fun aDifferentListenerIsNeverFresh() {
        val window = RefreshWindow(tenMinutes)
        window.record("joyal", now = 1_000)

        assertFalse(window.isFresh("someone-else", now = 1_000))
    }

    @Test
    fun invalidateForgetsTheWork() {
        val window = RefreshWindow(tenMinutes)
        window.record("joyal", now = 1_000)
        window.invalidate()

        assertFalse(window.isFresh("joyal", now = 1_000))
    }

    @Test
    fun aClockThatWentBackwardsIsNotFresh() {
        // A device whose clock was corrected between the two reads must not be
        // told its cache is good for longer than the window.
        val window = RefreshWindow(tenMinutes)
        window.record("joyal", now = 5_000_000)

        assertFalse(window.isFresh("joyal", now = 1_000))
    }
}
