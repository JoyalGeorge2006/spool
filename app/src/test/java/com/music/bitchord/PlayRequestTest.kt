package com.music.bitchord

import com.music.bitchord.playback.PlayRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ordering that made a tap revert.
 *
 * A writer started before the tap must not land after it. These are the
 * sequences the service actually runs: the tap begins a request, work started
 * under an older one finishes late, and the late write is what used to put the
 * previous song back on screen with the player paused.
 */
class PlayRequestTest {

    @Test
    fun aWriteStartedBeforeTheTapIsNotCurrentAfterIt() {
        val requests = PlayRequest()
        val boundedContextStartedAt = requests.begin()

        // The listener taps a track while the context is still materialising.
        val tapStartedAt = requests.begin()

        assertFalse(requests.isCurrent(boundedContextStartedAt))
        assertTrue(requests.isCurrent(tapStartedAt))
    }

    @Test
    fun theLateWriterDropsItsWriteAndTheTapKeepsThePlayer() {
        val requests = PlayRequest()
        val lateWriter = requests.begin()
        val tap = requests.begin()

        // What the player holds is whatever the current request last wrote.
        var currentTrack = "the tapped song"

        // The writer started before the tap finally runs.
        if (!requests.isCurrent(lateWriter)) {
            // dropped: the previous song would have been written here
        } else {
            currentTrack = "the previous song"
        }

        assertEquals("the tapped song", currentTrack)
        assertTrue(requests.isCurrent(tap))
    }

    @Test
    fun aWriterStartedAfterTheTapStillLands() {
        val requests = PlayRequest()
        requests.begin()
        val topUp = requests.begin()

        assertTrue(requests.isCurrent(topUp))
    }

    @Test
    fun everyIntentInvalidatesTheOneBeforeIt() {
        val requests = PlayRequest()
        val first = requests.begin()
        val second = requests.begin()
        val third = requests.begin()

        assertFalse(requests.isCurrent(first))
        assertFalse(requests.isCurrent(second))
        assertTrue(requests.isCurrent(third))
        assertEquals(third, requests.current())
    }
}
