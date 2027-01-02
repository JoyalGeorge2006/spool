package com.music.bitchord

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.spotify.LocalPlaylistStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The DJ's "keep this set" path, against the store it actually writes to.
 *
 * The songs must come back in the order the set plays them: a set is a sequence, and a playlist that
 * shuffles it on the way in has already lost what the listener asked to keep.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class LocalPlaylistStoreTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        LocalPlaylistStore.init(context)
    }

    @Test
    fun `a saved set keeps its songs in order`() {
        val songs = listOf(
            Song(videoId = "a", title = "One", artist = "X", thumbnailUrl = null),
            Song(videoId = "b", title = "Two", artist = "Y", thumbnailUrl = null),
            Song(videoId = "c", title = "Three", artist = "Z", thumbnailUrl = null),
        )
        val made = LocalPlaylistStore.savePlaylist("Friday night", songs)
        val read = LocalPlaylistStore.playlists.value.first { it.id == made.id }
        assertEquals("Friday night", read.title)
        assertEquals(3, read.songs.size)
        assertEquals(listOf("a", "b", "c"), read.songs.map { it.videoId })
    }

    @Test
    fun `a saved set appears at the head of the list`() {
        val first = LocalPlaylistStore.savePlaylist("First", listOf(Song("a", "One", "X", null)))
        val second = LocalPlaylistStore.savePlaylist("Second", listOf(Song("b", "Two", "Y", null)))
        val ids = LocalPlaylistStore.playlists.value.map { it.id }
        assertTrue(ids.indexOf(second.id) < ids.indexOf(first.id))
    }
}
