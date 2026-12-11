package com.music.bitchord

import com.music.bitchord.data.model.Song
import com.music.bitchord.download.DownloadProgress
import com.music.bitchord.download.DownloadSession
import com.music.bitchord.download.DownloadState
import com.music.bitchord.download.Downloads
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * What a track's row says after the service draining the queue has gone.
 *
 * Worth pinning because the failure is invisible in code and permanent on
 * screen: Android 15 stops a dataSync service at its daily cap, and everything
 * the queue was holding at that moment has nobody left to finish it. Left
 * alone, those rows read as a download that is still going, the manager's
 * indicator stays up over an empty queue, and the track can never be asked for
 * again because a queued id counts as already in flight.
 *
 * The other half of the rule matters just as much: a track a playlist sync
 * claimed is being fetched by the sync's own job, which the service stopping
 * does not touch, so it must not be swept up with the rest.
 */
class DownloadStoppedQueueTest {

    private val ids = listOf("stopped-a", "stopped-b")

    private fun song(id: String) = Song(videoId = id, title = id, artist = "Artist", thumbnailUrl = null)

    @Before
    fun reset() = clearState()

    @After
    fun tearDown() = clearState()

    /** Both are process-wide singletons; a test that leaves a row behind breaks the next one. */
    private fun clearState() {
        ids.forEach(Downloads::cancel)
        DownloadSession.clear()
    }

    @Test
    fun `a track the queue was holding is settled as failed, not left at its last percentage`() {
        DownloadSession.queued(song("stopped-a"))
        DownloadSession.running("stopped-a", 0.43f)

        Downloads.settleAbandoned(listOf("stopped-a"))

        val row = DownloadSession.state.value.items.single()
        assertEquals(DownloadProgress.Failed(Downloads.STOPPED_REFUSAL), row.progress)
        // What the manager offers Retry from, and what dismissFailure clears.
        assertEquals(DownloadState.Failed(Downloads.STOPPED_REFUSAL), Downloads.active.value["stopped-a"])
    }

    @Test
    fun `nothing is left waiting, so the indicator can be dismissed`() {
        DownloadSession.queued(song("stopped-a"))
        DownloadSession.queued(song("stopped-b"))
        DownloadSession.markSeen()

        Downloads.settleAbandoned(ids)

        val settled = DownloadSession.state.value
        assertFalse("nothing is still in flight", settled.busy)
        assertEquals(2, settled.failed)
        // The outcome landed after the last visit, so it is worth showing once...
        assertTrue(settled.visible)
        // ...and a look at it is the end of it.
        DownloadSession.markSeen()
        assertFalse(DownloadSession.state.value.visible)
    }

    @Test
    fun `a track a playlist sync is fetching is not the service's to give up on`() {
        // A sync claims its tracks in the running map without ever putting them
        // in the queue the service drains, which is exactly the shape onStopped
        // must leave alone: the sync's own job is still fetching them.
        val sync = Downloads.claimForSync(listOf(song("stopped-a")), HashSet()).single()

        Downloads.onStopped()

        assertTrue("the sync's claim survives the stop", Downloads.busy())
        assertFalse("and is not settled as a failed download", "stopped-a" in Downloads.active.value)

        Downloads.onIdle(sync)
        assertFalse(Downloads.busy())
    }
}
