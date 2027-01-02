package com.music.bitchord.dj

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the DJ understands from what is typed.
 *
 * Rules, not a model: every case here is a sentence a listener would actually type, and the assertion is
 * on the field it must fill. Nothing is loosened to make a case pass; a shape the parser cannot place is
 * expected to come back empty rather than guessed at.
 */
class DjRequestParserTest {

    private fun track(id: String, artist: String, album: String?, genre: String?, playlists: List<String> = emptyList()) =
        DjTrack(id = id, title = id, artist = artist, album = album, genre = genre, playlists = playlists)

    private val pool = listOf(
        track("a1", "Arijit Singh", "Uncut", "Bollywood"),
        track("a2", "Arijit Singh", "Soulmate", "Bollywood"),
        track("b1", "The Neighbourhood", "Wiped Out!", "Indie Rock"),
        track("b2", "The Neighbourhood", "I Love You", "Indie Rock"),
        track("c1", "Sushin Shyam", "Bheeshma Parvam", "Malayalam"),
        track("d1", "Bonobo", "Migration", "Downtempo", listOf("Late night")),
        track("d2", "Fred again..", "Actual Life 3", "Electronic", listOf("Late night")),
    )

    @Test
    fun `an album named outright is understood`() {
        val r = DjRequestParser.parse("play Migration", pool)
        assertEquals("Migration", r.album)
        assertEquals("Bonobo", r.artist)
    }

    @Test
    fun `an album alone names its artist`() {
        val r = DjRequestParser.parse("Wiped Out!", pool)
        assertEquals("Wiped Out!", r.album)
        assertEquals("The Neighbourhood", r.artist)
    }

    @Test
    fun `a playlist named outright is understood`() {
        val r = DjRequestParser.parse("something from Late night", pool)
        assertEquals("Late night", r.playlist)
    }

    @Test
    fun `a genre said no to is left out`() {
        val r = DjRequestParser.parse("malayalam songs no bollywood", pool)
        // The exclusion list holds normalised keys by design: DjTrack.genreKey lower-cases the genre
        // once, and exclusionsIn() builds its list from that same key, so "Bollywood" here would be
        // asserting a display form against a normalised key.
        assertTrue("bollywood" in r.excludeGenres)
        assertTrue(r.genre != "Bollywood")
    }

    @Test
    fun `an artist said no to is left out`() {
        val r = DjRequestParser.parse("indie rock without The Neighbourhood", pool)
        assertTrue(r.excludeArtists.any { it.equals("The Neighbourhood", ignoreCase = true) })
    }

    @Test
    fun `a plain no invents nothing`() {
        val r = DjRequestParser.parse("no idea what to play", pool)
        assertTrue(r.excludeArtists.isEmpty())
        assertTrue(r.excludeGenres.isEmpty())
    }

    @Test
    fun `two artists in one ask are both kept`() {
        val r = DjRequestParser.parse("Arijit Singh and Bonobo", pool)
        assertTrue(r.artists.any { it.equals("Arijit Singh", ignoreCase = true) })
        assertTrue(r.artists.any { it.equals("Bonobo", ignoreCase = true) })
    }

    @Test
    fun `an ask naming nothing usable stays empty`() {
        val r = DjRequestParser.parse("zzzz qqqq", pool)
        assertNull(r.artist)
        assertNull(r.album)
        assertNull(r.playlist)
    }
}
