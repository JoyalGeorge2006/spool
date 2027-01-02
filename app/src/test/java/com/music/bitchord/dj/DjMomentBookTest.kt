package com.music.bitchord.dj

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The on-device record of what he plays at which weekday and hour, and the places he plays it in. */
class DjMomentBookTest {

    @Test
    fun `a moment book counts by weekday and hour`() {
        val book = DjMomentBook()
        repeat(3) { book.record(weekday = 3, hour = 21, artist = "Radiohead", themeKey = "mood:NIGHT") }
        book.record(weekday = 4, hour = 21, artist = "Radiohead", themeKey = null)
        assertEquals(mapOf("radiohead" to 3), book.artists(3, 21))
        assertEquals(mapOf("mood:NIGHT" to 3), book.themes(3, 21))
        assertEquals(mapOf("radiohead" to 1), book.artists(4, 21))
        assertTrue("another hour knows nothing", book.artists(3, 20).isEmpty())
    }

    @Test
    fun `an empty book says nothing`() {
        val book = DjMomentBook()
        assertTrue(book.artists(1, 9).isEmpty())
        assertTrue(book.themes(1, 9).isEmpty())
        assertTrue(DjMomentBook.decode(null).artists(1, 9).isEmpty())
        assertTrue(DjMomentBook.decode("").themes(1, 9).isEmpty())
    }

    @Test
    fun `a moment book survives being written down`() {
        val book = DjMomentBook()
        book.record(1, 8, "A", "favorites")
        book.record(1, 8, "A", "favorites")
        book.record(6, 23, "B", null)
        val back = DjMomentBook.decode(book.encode())
        assertEquals(book.artists(1, 8), back.artists(1, 8))
        assertEquals(book.themes(1, 8), back.themes(1, 8))
        assertEquals(book.artists(6, 23), back.artists(6, 23))
    }

    @Test
    fun `the last play of each track becomes a moment`() {
        val zone = ZoneId.of("Asia/Kolkata")
        val evening = ZonedDateTime.of(2026, 3, 4, 21, 30, 0, 0, zone).toInstant().toEpochMilli()
        val morning = ZonedDateTime.of(2026, 3, 5, 7, 15, 0, 0, zone).toInstant().toEpochMilli()
        val book = DjMomentBook.fromLastPlays(
            listOf("Radiohead" to evening, "Portishead" to evening, "Portishead" to morning, "Nobody" to 0L),
            zone,
        )
        // 4 March 2026 is a Wednesday (3), 5 March a Thursday (4).
        assertEquals(mapOf("radiohead" to 1, "portishead" to 1), book.artists(3, 21))
        assertEquals(mapOf("portishead" to 1), book.artists(4, 7))
        assertTrue("a track never played is not a moment", book.artists(3, 0).isEmpty())
    }

    @Test
    fun `a place says nothing until it has been seen enough`() {
        val places = DjPlaceBook()
        val lat = 10.5
        val lon = 76.2
        places.learn(lat, lon, "mood:PARTY", 0.9)
        places.learn(lat + 0.0005, lon, "mood:PARTY", 0.9)
        assertNull("two plays is not enough", places.themeAt(lat, lon))
        places.learn(lat, lon + 0.0005, "mood:PARTY", 0.9)
        assertEquals("three plays of one theme", "mood:PARTY", places.themeAt(lat, lon))
        assertEquals("and it knows how familiar it is", 0.9, places.familiarAt(lat, lon)!!, 1e-9)
    }

    @Test
    fun `a place with no one kind of thing says nothing`() {
        val places = DjPlaceBook()
        repeat(2) { places.learn(10.5, 76.2, "mood:PARTY", null) }
        repeat(2) { places.learn(10.5, 76.2, "mood:CHILL", null) }
        assertNull("half is not six in ten", places.themeAt(10.5, 76.2))
        assertNull("and no familiar reading from no samples", places.familiarAt(10.5, 76.2))
    }

    @Test
    fun `two fixes inside a place are one place, and far ones are two`() {
        val places = DjPlaceBook()
        places.learn(10.5000, 76.2000, null, null)
        places.learn(10.5005, 76.2005, null, null) // ~70 m away
        assertEquals(1, places.size())
        places.learn(10.6000, 76.2000, null, null) // ~11 km away
        assertEquals(2, places.size())
    }

    @Test
    fun `a place book survives being written down`() {
        val places = DjPlaceBook()
        repeat(3) { places.learn(10.5, 76.2, "mood:PARTY", 0.75) }
        repeat(3) { places.learn(11.5, 75.2, "favorites", 0.25) }
        val back = DjPlaceBook.decode(places.encode())
        assertEquals("mood:PARTY", back.themeAt(10.5, 76.2))
        assertEquals(0.75, back.familiarAt(10.5, 76.2)!!, 1e-9)
        assertEquals("favorites", back.themeAt(11.5, 75.2))
        assertEquals(2, back.size())
    }
}
