package com.music.bitchord

import com.music.bitchord.data.model.Song
import com.music.bitchord.data.stats.RankedSong
import com.music.bitchord.data.stats.ReplaySummary
import com.music.bitchord.ui.replay.ReplaySoundtrack
import com.music.bitchord.ui.replay.ReplayStoryPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Which song each Replay card plays.
 *
 * The rules are worth pinning because every one of them is a decision someone
 * can only see on screen: which card gets the number one song, that no song is
 * heard twice, and that a story with fewer songs than cards goes quiet rather
 * than starting over.
 */
class ReplaySoundtrackTest {

    private val allPages = ReplayStoryPage.ordered

    @Test
    fun `the number one song is heard on the songs card`() {
        val clips = ReplaySoundtrack.clips(summary(8), allPages)
        assertEquals("song 1", clips[ReplayStoryPage.SONGS]?.song?.videoId)
        assertEquals(ReplaySoundtrack.LEAD_MILLIS, clips[ReplayStoryPage.SONGS]?.durationMs)
    }

    @Test
    fun `every other card takes the next song in rank order`() {
        val clips = ReplaySoundtrack.clips(summary(8), allPages)
        assertEquals("song 2", clips[ReplayStoryPage.INTRO]?.song?.videoId)
        assertEquals("song 3", clips[ReplayStoryPage.MINUTES]?.song?.videoId)
        assertEquals("song 4", clips[ReplayStoryPage.ARTISTS]?.song?.videoId)
        assertEquals("song 5", clips[ReplayStoryPage.ALBUMS]?.song?.videoId)
        assertEquals("song 6", clips[ReplayStoryPage.GENRES]?.song?.videoId)
        assertEquals("song 7", clips[ReplayStoryPage.HABITS]?.song?.videoId)
        assertEquals("song 8", clips[ReplayStoryPage.SUMMARY]?.song?.videoId)
        clips.values.filter { it.page != ReplayStoryPage.SONGS }.forEach {
            assertEquals(ReplaySoundtrack.REST_MILLIS, it.durationMs)
        }
    }

    @Test
    fun `no song is heard twice`() {
        val clips = ReplaySoundtrack.clips(summary(8), allPages)
        assertEquals(clips.size, clips.values.map { it.song.videoId }.toSet().size)
    }

    @Test
    fun `fewer songs than cards leaves the rest silent rather than repeating`() {
        val clips = ReplaySoundtrack.clips(summary(3), allPages)
        assertEquals(3, clips.size)
        assertEquals("song 1", clips[ReplayStoryPage.SONGS]?.song?.videoId)
        assertEquals("song 2", clips[ReplayStoryPage.INTRO]?.song?.videoId)
        assertEquals("song 3", clips[ReplayStoryPage.MINUTES]?.song?.videoId)
        assertNull(clips[ReplayStoryPage.ARTISTS])
        assertNull(clips[ReplayStoryPage.SUMMARY])
    }

    @Test
    fun `a card that is not shown takes no song, and the ones after it do not shift`() {
        // Albums and genres drop out of the story when there is nothing in
        // them. Their songs must not be handed to the cards that remain: the
        // rank belongs to the card, not to the position in this list.
        val pages = allPages - ReplayStoryPage.ALBUMS - ReplayStoryPage.GENRES
        val clips = ReplaySoundtrack.clips(summary(8), pages)
        assertNull(clips[ReplayStoryPage.ALBUMS])
        assertNull(clips[ReplayStoryPage.GENRES])
        assertEquals("song 7", clips[ReplayStoryPage.HABITS]?.song?.videoId)
        assertEquals("song 8", clips[ReplayStoryPage.SUMMARY]?.song?.videoId)
    }

    @Test
    fun `nothing played is a silent story`() {
        val clips = ReplaySoundtrack.clips(summary(0), allPages)
        assertTrue(clips.isEmpty())
        allPages.forEach { page ->
            assertEquals(ReplaySoundtrack.REST_MILLIS, ReplaySoundtrack.durationMs(page, hasClip = false))
        }
    }

    @Test
    fun `the songs card only gets the longer read when it has a song`() {
        assertEquals(ReplaySoundtrack.LEAD_MILLIS, ReplaySoundtrack.durationMs(ReplayStoryPage.SONGS, hasClip = true))
        assertEquals(ReplaySoundtrack.REST_MILLIS, ReplaySoundtrack.durationMs(ReplayStoryPage.SONGS, hasClip = false))
        assertEquals(ReplaySoundtrack.REST_MILLIS, ReplaySoundtrack.durationMs(ReplayStoryPage.INTRO, hasClip = true))
    }

    /** A summary with [count] ranked songs, already in the order it ranks them. */
    private fun summary(count: Int): ReplaySummary = ReplaySummary(
        period = null,
        label = "Test",
        totalMs = 3_600_000L,
        totalPlays = count,
        songs = (1..count).map { rank ->
            RankedSong(
                song = Song(
                    videoId = "song $rank",
                    title = "Track $rank",
                    artist = "Artist $rank",
                    thumbnailUrl = null,
                ),
                ms = 60_000L * (count - rank + 1),
                plays = count - rank + 1,
            )
        },
        artists = emptyList(),
        albums = emptyList(),
        genres = emptyList(),
        hourOfDay = List(24) { 0L },
        busiestDay = null,
        busiestDayMs = 0L,
        distinctSongs = count,
        distinctArtists = 0,
        distinctAlbums = 0,
        since = null,
    )
}
