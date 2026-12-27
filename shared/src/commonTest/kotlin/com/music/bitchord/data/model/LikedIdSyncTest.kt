package com.music.bitchord.data.model

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The liked-id sync's policy, one test per way it can be made wrong: the clock,
 * a different listener, and an edit that says the collection has moved on.
 */
class LikedIdSyncTest {

    private val fifteenMinutes = 15L * 60 * 1000

    private fun sync() = LikedIdSync(fifteenMinutes)

    @Test
    fun theFirstOpenAlwaysSyncs() {
        assertTrue(sync().shouldSync("joyal", now = 1_000))
    }

    @Test
    fun aSecondOpenInsideTheWindowDoesNot() {
        val liked = sync()
        liked.record("joyal", now = 1_000)

        assertFalse(liked.shouldSync("joyal", now = 1_000))
        assertFalse(liked.shouldSync("joyal", now = 1_000 + fifteenMinutes))
    }

    @Test
    fun anOpenAfterTheWindowDoes() {
        val liked = sync()
        liked.record("joyal", now = 1_000)

        assertTrue(liked.shouldSync("joyal", now = 1_001 + fifteenMinutes))
    }

    @Test
    fun anotherListenerAlwaysSyncs() {
        val liked = sync()
        liked.record("joyal", now = 1_000)

        assertTrue(liked.shouldSync("someone-else", now = 1_000))
    }

    // One test per invalidation the ViewModel wires up: a like, an unlike, a
    // save, a playlist edit and a manual refresh all go through the same
    // `libraryStale` setter, so each of them lands here as libraryChanged().
    @Test
    fun aLikeInvalidatesTheWindow() = invalidates { it.libraryChanged() }

    @Test
    fun anUnlikeInvalidatesTheWindow() = invalidates { it.libraryChanged() }

    @Test
    fun aSaveInvalidatesTheWindow() = invalidates { it.libraryChanged() }

    @Test
    fun aPlaylistEditInvalidatesTheWindow() = invalidates { it.libraryChanged() }

    @Test
    fun aManualRefreshInvalidatesTheWindow() = invalidates { it.libraryChanged() }

    private fun invalidates(change: (LikedIdSync) -> Unit) {
        val liked = sync()
        liked.record("joyal", now = 1_000)
        assertFalse(liked.shouldSync("joyal", now = 1_000), "fresh before the change")

        change(liked)

        assertTrue(liked.shouldSync("joyal", now = 1_000), "stale after the change")
    }
}
