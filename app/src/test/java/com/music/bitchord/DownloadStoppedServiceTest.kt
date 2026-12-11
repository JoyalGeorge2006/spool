package com.music.bitchord

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.download.DownloadProgress
import com.music.bitchord.download.DownloadSession
import com.music.bitchord.download.DownloadState
import com.music.bitchord.download.Downloads
import kotlinx.coroutines.Job
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The queue itself across a stop: what it was holding, what the listener sees
 * afterwards, and whether the same track can be asked for again.
 *
 * The shape being checked is the one Android 15 creates on its own, when it
 * stops a dataSync service at the daily cap with a download half done. The
 * track is not lost and nothing is corrupt: the row has to read as failed so
 * the manager can offer Retry, and the queue has to let that Retry through
 * instead of treating the track as still in flight.
 */
@RunWith(RobolectricTestRunner::class)
class DownloadStoppedServiceTest {

    private lateinit var context: Context
    private var wifiOnly = true
    private val ids = listOf("svc-a", "svc-b")

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        wifiOnly = AppSettings.wifiOnlyDownloads.value
        // The queue's own Wi-Fi rule is not what is under test here.
        AppSettings.wifiOnlyDownloads.value = false
        Downloads.init(context)
        clearState()
    }

    @After
    fun tearDown() {
        clearState()
        AppSettings.wifiOnlyDownloads.value = wifiOnly
    }

    private fun clearState() {
        ids.forEach(Downloads::cancel)
        DownloadSession.clear()
    }

    private fun song(id: String) = Song(videoId = id, title = id, artist = "Artist", thumbnailUrl = null)

    @Test
    fun `stopping with a track in hand settles it and leaves the queue empty`() {
        Downloads.enqueue(context, song("svc-a"))
        assertEquals("svc-a", Downloads.takeNext()?.videoId)
        assertTrue("the worker is holding a track", Downloads.busy())

        Downloads.onStopped()

        assertFalse("nothing is in flight any more", Downloads.busy())
        assertEquals(DownloadState.Failed(Downloads.STOPPED_REFUSAL), Downloads.active.value["svc-a"])
        assertEquals(
            DownloadProgress.Failed(Downloads.STOPPED_REFUSAL),
            DownloadSession.state.value.items.single().progress,
        )
    }

    @Test
    fun `stopping with tracks still waiting settles those too`() {
        Downloads.enqueue(context, song("svc-a"))
        Downloads.enqueue(context, song("svc-b"))
        Downloads.takeNext()

        Downloads.onStopped()

        assertFalse(Downloads.busy())
        assertTrue(
            "every row that was waiting is over",
            DownloadSession.state.value.items.all { it.progress is DownloadProgress.Failed },
        )
        assertEquals(2, DownloadSession.state.value.failed)
    }

    @Test
    fun `the same track can be asked for again after the stop`() {
        Downloads.enqueue(context, song("svc-a"))
        Downloads.takeNext()
        Downloads.onStopped()

        // What the manager's Retry does. It must not be turned away as a track
        // that is already in flight, which is what left a dead button.
        Downloads.enqueue(context, song("svc-a"))

        assertEquals(DownloadState.Queued, Downloads.active.value["svc-a"])
        assertEquals(DownloadProgress.Queued, DownloadSession.state.value.items.single().progress)
        assertTrue(Downloads.busy())
    }

    @Test
    fun `a late report from the stopped service changes nothing`() {
        Downloads.enqueue(context, song("svc-a"))
        val old = Downloads.takeNext()!!
        Downloads.onStopped()
        val settled = DownloadSession.state.value.items.single().progress

        // The old worker's own report, arriving after the queue has already been
        // given up on. Its claim is gone, so there is nothing for it to release
        // and nothing on screen for it to overwrite.
        Downloads.onIdle(old)

        assertEquals(settled, DownloadSession.state.value.items.single().progress)
        assertEquals(DownloadState.Failed(Downloads.STOPPED_REFUSAL), Downloads.active.value["svc-a"])
        assertFalse(Downloads.busy())
    }

    @Test
    fun `an old worker's report cannot release the claim a restart has already made`() {
        Downloads.enqueue(context, song("svc-a"))
        val old = Downloads.takeNext()!!
        Downloads.onStopped()

        // The listener taps Retry and the restarted service claims the same
        // track before the old worker gets a word in.
        Downloads.enqueue(context, song("svc-a"))
        val fresh = Downloads.takeNext()!!
        assertTrue(Downloads.busy())

        Downloads.onIdle(old)

        assertTrue("the fresh claim is still held", Downloads.busy())
        // And it is still a working claim, not a stuck one: the new worker can
        // attach to it and give it back.
        Downloads.onRunning(fresh, Job())
        Downloads.onIdle(fresh)
        assertFalse(Downloads.busy())
    }

    @Test
    fun `a stopped worker cannot attach its job to the claim a restart has made`() {
        Downloads.enqueue(context, song("svc-a"))
        val old = Downloads.takeNext()!!
        Downloads.onStopped()

        Downloads.enqueue(context, song("svc-a"))
        val fresh = Downloads.takeNext()!!
        Downloads.onRunning(fresh, Job())

        // The stopped worker's own attach, arriving after the restart's. The id
        // is in the queue again, so an "is this id running" check would let it
        // through and leave the fresh claim held by a job that never reports.
        val oldJob = Job()
        Downloads.onRunning(old, oldJob)

        assertTrue("the stopped worker's job is stopped on arrival", oldJob.isCancelled)
        // The claim still answers to the restart and to nothing else.
        Downloads.onIdle(fresh)
        assertFalse(Downloads.busy())
    }

    @Test
    fun `a claim a stopped worker re-attached to still belongs to the restart`() {
        Downloads.enqueue(context, song("svc-a"))
        val old = Downloads.takeNext()!!
        Downloads.onStopped()

        Downloads.enqueue(context, song("svc-a"))
        val fresh = Downloads.takeNext()!!

        // The other order: the stopped worker attaches first, before the
        // restarted worker has its job. The claim is still not the old
        // worker's, and the restarted one must still be able to use it.
        val oldJob = Job()
        Downloads.onRunning(old, oldJob)
        assertTrue(oldJob.isCancelled)

        val freshJob = Job()
        Downloads.onRunning(fresh, freshJob)
        assertFalse("the restarted worker's job is left running", freshJob.isCancelled)

        Downloads.onIdle(fresh)
        assertFalse(Downloads.busy())
    }

    @Test
    fun `a track whose file landed before the stop is settled as done, not failed`() {
        // The record of a finished download, written where the app reads it when
        // it starts: the real path, not a stub of it.
        context.getSharedPreferences("bitchord_settings", Context.MODE_PRIVATE).edit()
            .putString("downloaded_tracks", """{"svc-a":"content://media/external/audio/media/7"}""")
            .commit()
        Downloads.init(context)

        Downloads.enqueue(context, song("svc-a"))
        Downloads.takeNext()

        Downloads.onStopped()

        // The file is on disk, so the row says finished. Left at its last
        // percentage it would read as a download still going over a queue with
        // nothing in it.
        assertEquals(
            DownloadProgress.Done,
            DownloadSession.state.value.items.single().progress,
        )
        assertNull("nothing is left claiming the track", Downloads.active.value["svc-a"])
        assertFalse(Downloads.busy())
    }

    @Test
    fun `a finished track is not swept up with the queue`() {
        Downloads.enqueue(context, song("svc-a"))
        Downloads.enqueue(context, song("svc-b"))
        val done = Downloads.takeNext()!!
        // As a completed download leaves it: done in the manager, its claim
        // given back, out of the queue.
        DownloadSession.done("svc-a")
        Downloads.onIdle(done)

        Downloads.onStopped()

        val rows = DownloadSession.state.value.items.associate { it.videoId to it.progress }
        assertEquals(DownloadProgress.Done, rows["svc-a"])
        assertEquals(DownloadProgress.Failed(Downloads.STOPPED_REFUSAL), rows["svc-b"])
    }
}
