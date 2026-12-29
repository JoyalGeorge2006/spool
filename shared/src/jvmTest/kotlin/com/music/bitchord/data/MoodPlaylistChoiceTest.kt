package com.music.bitchord.data

import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A mood's tile and its queue draw their playlists from the same shelf, and the
 * ones naming the listener's language come first. See [TopPicks.moodPlaylists].
 */
class MoodPlaylistChoiceTest {

    private val malayalam = MusicRegion.Language("malayalam", "Malayalam", listOf("malayalam", "mollywood"))

    private fun playlist(title: String) = ShelfItem(
        title = title,
        subtitle = "",
        thumbnailUrl = null,
        videoId = null,
        browseId = "VLPL$title".replace(" ", ""),
    )

    private fun shelf(vararg items: ShelfItem) = HomeShelf(title = "Romance", items = items.toList())

    @Test
    fun aPlaylistNamingTheListenersLanguageComesFirst() {
        val chosen = TopPicks.moodPlaylists(
            shelf(playlist("Pop romance"), playlist("Malayalam love songs"), playlist("Slow love")),
            langs = listOf(malayalam),
        )
        assertEquals("Malayalam love songs", chosen.first().title)
        assertEquals(3, chosen.size)
    }

    @Test
    fun onlyPlaylistsAreChosen() {
        val album = ShelfItem(
            title = "An album",
            subtitle = "",
            thumbnailUrl = null,
            videoId = null,
            browseId = "MPREb_album",
        )
        val chosen = TopPicks.moodPlaylists(shelf(album, playlist("Romance")), langs = emptyList())
        assertEquals(listOf("Romance"), chosen.map { it.title })
    }

    @Test
    fun noMoreThanEightPlaylistsAreDrawnFrom() {
        val many = (1..12).map { playlist("Love $it") }.toTypedArray()
        val chosen = TopPicks.moodPlaylists(shelf(*many), langs = emptyList())
        assertEquals(8, chosen.size)
        assertTrue(chosen.all { it.browseId?.startsWith("VL") == true })
    }
}
