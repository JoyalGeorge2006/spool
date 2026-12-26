package com.music.bitchord

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.stats.ListeningStats
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * "Jump back in" is drawn from the listening record this phone keeps, and Home
 * asks for it on every cold start.
 *
 * The store used to be opened by the startup thread alone, as one lane of ten
 * that run one after another, and until that lane ran [ListeningStats.recent]
 * answered nothing — so the shelf that needs no request waited for the history
 * request instead. Home opens it itself now, and the startup lane still opens
 * it afterwards on its own thread. What these pin is that the second open is a
 * no-op: it must not reset the record, and a play recorded before it is still
 * there after it.
 *
 * The record is process-wide, so each test says what it did rather than what
 * the whole store holds: the plays are in, and the newer of the two is above
 * the older.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ListeningStatsRecentsTest {

    private fun song(videoId: String, title: String) =
        Song(videoId = videoId, title = title, artist = "Artist", thumbnailUrl = null)

    @Test
    fun `the shelf answers from the store the first caller opened`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        ListeningStats.init(context)
        ListeningStats.record(song("v1", "One"), 60_000, countsAsPlay = true)
        // Two plays a moment apart, so "newest first" is a fact rather than a
        // tie the sort is free to break either way.
        Thread.sleep(5)
        ListeningStats.record(song("v2", "Two"), 60_000, countsAsPlay = true)

        val ids = ListeningStats.recent(20).map { it.videoId }

        assertTrue("v1 is in the shelf", "v1" in ids)
        assertTrue("v2 is in the shelf", "v2" in ids)
        assertTrue("v2 is above v1", ids.indexOf("v2") < ids.indexOf("v1"))
    }

    @Test
    fun `a second open of the store leaves the record it already holds`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        ListeningStats.init(context)
        ListeningStats.record(song("v3", "Three"), 60_000, countsAsPlay = true)
        Thread.sleep(5)
        ListeningStats.record(song("v4", "Four"), 60_000, countsAsPlay = true)

        // The startup thread's lane, arriving after Home already opened it.
        ListeningStats.init(context)

        val ids = ListeningStats.recent(20).map { it.videoId }

        assertTrue("v3 survived the second open", "v3" in ids)
        assertTrue("v4 survived the second open", "v4" in ids)
        assertEquals("the newest play leads the shelf", "v4", ids.first())
        assertEquals(1, ListeningStats.recent(1).size)
    }
}
