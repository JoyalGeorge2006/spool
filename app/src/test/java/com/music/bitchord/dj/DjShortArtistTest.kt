package com.music.bitchord.dj

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * An artist named outright, in a library that only has two songs by them.
 *
 * The four-song floor is about a library, not about a name. A listener who asks for one artist gets that
 * artist, down to a single song; and an artist the library holds nothing of is a miss, not a widening,
 * because widening plays someone else while claiming to have stretched.
 */
class DjShortArtistTest {

    private fun t(id: String, artist: String, plays: Int = 1) =
        DjTrack(id = id, title = id, artist = artist, album = "Album $id", plays = plays)

    private val pool = listOf(
        t("s1", "Sushin Shyam"), t("s2", "Sushin Shyam"),
        t("o1", "Other One"), t("o2", "Other One"), t("o3", "Other Two"),
        t("o4", "Other Two"), t("o5", "Other Three"), t("o6", "Other Three"),
    )

    private fun planner(artist: String) = DjPlanner(
        pool,
        now = 1_700_000_000_000L,
        seed = 7L,
        blockSize = 20,
        request = DjRequest(text = artist, artist = artist),
        genresOf = { emptyList() },
        recently = emptySet(),
        recentOrder = emptyList(),
        pastThemes = emptyList(),
        pastOpeners = emptyList(),
    )

    @Test
    fun `an artist with two songs makes a two song set`() {
        val block = planner("Sushin Shyam").next()
        assertNotNull(block)
        assertEquals(DjTheme.ByArtist("Sushin Shyam"), block!!.theme)
        assertEquals(2, block.tracks.size)
        assertTrue(block.tracks.all { it.leadArtist == "Sushin Shyam" })
    }

    @Test
    fun `an artist with one song makes a one song set`() {
        val only = listOf(t("x1", "Solo Artist")) + pool
        val p = DjPlanner(
            only, now = 1_700_000_000_000L, seed = 3L, blockSize = 20,
            request = DjRequest(text = "Solo Artist", artist = "Solo Artist"),
            genresOf = { emptyList() }, recently = emptySet(), recentOrder = emptyList(),
            pastThemes = emptyList(), pastOpeners = emptyList(),
        )
        val block = p.next()
        assertNotNull(block)
        assertEquals(1, block!!.tracks.size)
        assertEquals("Solo Artist", block.tracks.single().leadArtist)
    }

    @Test
    fun `an artist the library does not hold is a miss and not a widening`() {
        val p = planner("Nobody At All")
        assertNull(p.next())
        assertTrue(p.missedArtist)
        assertTrue("a miss must not claim a widening", !p.relaxed)
    }
}
