package com.music.bitchord.dj

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The moment the DJ plays into: the route, the charger, what he played at this hour, how the set is
 * going, and the place. Every signal is tested twice, once with a value and once unknown, because the
 * rule they all live under is that an unknown signal leaves the planner exactly as it was.
 */
class DjMomentTest {

    private val day = 24L * 60 * 60 * 1000

    /** A fixed local hour, so the tests do not depend on the machine's time zone. */
    private fun at(hour: Int, minute: Int = 0): Long =
        ZonedDateTime.of(2026, 3, 4, hour, minute, 0, 0, ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun track(
        id: String,
        artist: String,
        title: String = "Song $id",
        plays: Int = 5,
        language: String? = null,
    ): DjTrack {
        val now = at(12)
        return DjTrack(
            id = id,
            title = title,
            artist = artist,
            album = null,
            plays = plays,
            plays30 = 0,
            lastPlayedAt = now - 30 * day,
            addedAt = now - 400 * day,
            language = language,
        )
    }

    private fun planner(
        pool: List<DjTrack>,
        context: DjContext?,
        hour: Int = 15,
        seed: Long = 3L,
        blockSize: Int = 8,
        request: DjRequest? = null,
    ) = DjPlanner(
        pool,
        at(hour),
        seed = seed,
        blockSize = blockSize,
        request = request,
        context = context ?: DjContext.NONE,
        genresOf = { emptyList() },
    )

    private fun blocks(pool: List<DjTrack>, context: DjContext?, hour: Int = 15, seed: Long = 3L, sets: Int = 3): List<String> {
        val p = planner(pool, context, hour = hour, seed = seed, blockSize = 6)
        return (1..sets).map { i ->
            val b = p.next()
            if (b == null) "none" else "$i:${b.theme.key}:" + b.tracks.joinToString(",") { it.id }
        }
    }

    /** Three moods a set could open on, and a library that can make any of them. */
    private fun mixedMoods(): List<DjTrack> =
        (1..6).map { track("c$it", "Chill Artist $it", "Chill Song $it") } +
            (1..6).map { track("p$it", "Party Artist $it", "Party Song $it") } +
            (1..6).map { track("e$it", "Energy Artist $it", "Energy Rock $it") }

    private fun themeCounts(pool: List<DjTrack>, context: DjContext?, hour: Int, seeds: Int = 12): Map<String, Int> =
        (1..seeds).mapNotNull { planner(pool, context, hour = hour, seed = it.toLong(), blockSize = 6).next()?.theme?.key }
            .groupingBy { it }.eachCount()

    // ── Unknown is today ────────────────────────────────────────────────────

    @Test
    fun `an unknown moment plans exactly the same sets`() {
        val pool = mixedMoods()
        for (seed in 1L..6L) {
            val before = blocks(pool, null, seed = seed)
            assertEquals("seed $seed, no context at all", before, blocks(pool, DjContext.NONE, seed = seed))
            // The region has no rule of its own: knowing it must not move a single song.
            assertEquals("seed $seed, region only", before, blocks(pool, DjContext(region = "IN"), seed = seed))
        }
    }

    // ── Route ───────────────────────────────────────────────────────────────

    @Test
    fun `a car gets a longer set and nothing new`() {
        val familiar = (1..20).map { track("f$it", "Familiar $it", "Chill Song f$it") }
        val fresh = (1..12).map { track("n$it", "New $it", "Chill Song n$it", plays = 0) }
        val pool = familiar + fresh

        val plain = planner(pool, null, blockSize = 8).next()
        assertNotNull(plain)
        assertEquals("the plain set is the block size", 8, plain!!.tracks.size)
        assertTrue("and it carries new songs", plain.tracks.any { it.plays == 0 })

        for (route in listOf(DjContext.Route.CAR, DjContext.Route.BLUETOOTH)) {
            val shared = planner(pool, DjContext(route = route), blockSize = 8).next()
            assertNotNull("$route", shared)
            assertEquals("$route set length", 12, shared!!.tracks.size)
            assertEquals("$route plays nothing new", 0, shared.tracks.count { it.plays == 0 })
        }
    }

    @Test
    fun `a car never asks for more than the block size the settings allow`() {
        // The settings go up to fifty songs; half again would be past the biggest set the DJ makes.
        val pool = (1..60).map { track("f$it", "Familiar $it", "Chill Song f$it") }
        val block = planner(pool, DjContext(route = DjContext.Route.CAR), blockSize = 50).next()
        assertNotNull(block)
        assertTrue("a set of ${block!!.tracks.size}", block.tracks.size in 1..50)
    }

    @Test
    fun `a speaker in the afternoon leaves the set exactly as it was`() {
        val pool = mixedMoods()
        for (seed in 1L..6L) {
            assertEquals(
                "seed $seed",
                blocks(pool, null, seed = seed),
                blocks(pool, DjContext(route = DjContext.Route.SPEAKER), seed = seed),
            )
        }
    }

    @Test
    fun `headphones late at night keep it quiet and take something new`() {
        val pool = mixedMoods()
        // Quiet: no set opens on the loud moods that the same hour would otherwise offer.
        val counts = themeCounts(pool, DjContext(route = DjContext.Route.HEADPHONES), hour = 23)
        assertTrue("quiet themes only: $counts", counts.keys.none { it == "mood:ENERGY" || it == "mood:PARTY" })
        val plain = themeCounts(pool, null, hour = 23)
        assertTrue("the hour alone offers them: $plain", plain.keys.any { it == "mood:ENERGY" || it == "mood:PARTY" })

        // Unfamiliar-tolerant: one more new song than the same library at the same hour without them.
        val familiar = (1..12).map { track("f$it", "Familiar $it", "Chill Song f$it") }
        val fresh = (1..12).map { track("n$it", "New $it", "Chill Song n$it", plays = 0) }
        val both = familiar + fresh
        val quiet = planner(both, DjContext(route = DjContext.Route.HEADPHONES), hour = 23, blockSize = 10).next()
        val open = planner(both, null, hour = 23, blockSize = 10).next()
        assertNotNull(quiet)
        assertNotNull(open)
        assertTrue(
            "new songs: ${quiet!!.tracks.count { it.plays == 0 }} against ${open!!.tracks.count { it.plays == 0 }}",
            quiet.tracks.count { it.plays == 0 } > open.tracks.count { it.plays == 0 },
        )
    }

    @Test
    fun `charging late at night winds down`() {
        val pool = mixedMoods()
        val counts = themeCounts(pool, DjContext(charging = true), hour = 23)
        assertTrue("soft themes only: $counts", counts.keys.none { it == "mood:ENERGY" || it == "mood:PARTY" })
        // In the afternoon the charger says nothing about the moment.
        for (seed in 1L..6L) {
            assertEquals(
                "seed $seed",
                blocks(pool, null, hour = 15, seed = seed),
                blocks(pool, DjContext(charging = true), hour = 15, seed = seed),
            )
        }
    }

    // ── Play history by hour and weekday ────────────────────────────────────

    @Test
    fun `what he plays at this hour lifts its theme`() {
        val pool = mixedMoods()
        val counts = themeCounts(pool, DjContext(themesHere = mapOf("mood:PARTY" to 4)), hour = 15)
        assertEquals("the theme he plays at this hour wins: $counts", "mood:PARTY", counts.maxByOrNull { it.value }!!.key)
        val plain = themeCounts(pool, null, hour = 15)
        assertTrue("without it the hour does not choose it: $plain", plain.keys.any { it != "mood:PARTY" })
    }

    @Test
    fun `what he plays at this hour lifts its songs`() {
        // Two artists, one of whom he plays at this hour: the song from that artist opens the set.
        val pool = (1..6).map { track("a$it", "Hourly", "Chill Song a$it", plays = 1) } +
            (1..6).map { track("b$it", "Other", "Chill Song b$it", plays = 1) }
        val withHistory = planner(pool, DjContext(playedHere = mapOf("hourly" to 3)), blockSize = 4).next()
        assertNotNull(withHistory)
        assertEquals("the artist he plays now opens it", "Hourly", withHistory!!.tracks.first().leadArtist)
        val without = planner(pool, null, blockSize = 4).next()
        assertNotNull(without)
        // And unknown is exactly today: the same set as no context at all.
        assertEquals(blocks(pool, null), blocks(pool, DjContext.NONE))
        assertNotNull(without)
    }

    // ── Skips, and a set that has run long ──────────────────────────────────

    @Test
    fun `skips in the first minute raise the bar for a theme`() {
        val pool = mixedMoods()
        // With the bar up the DJ takes the best theme rather than a good one, so the same library gives
        // one theme where it otherwise gives several.
        val after = themeCounts(pool, DjContext(earlySkips = { 2 }), hour = 15)
        assertEquals("one theme after early skips: $after", 1, after.size)
        val before = themeCounts(pool, null, hour = 15)
        assertTrue("several without them: $before", before.size > 1)
    }

    @Test
    fun `after early skips a widened set is not offered`() {
        // Three familiar songs and nine new: the only set this library can make is a widened one, which
        // the bar refuses. Without the skips it plays.
        val pool = (1..3).map { track("f$it", "Familiar $it") } +
            (1..9).map { track("n$it", "New $it", plays = 0) }
        assertNotNull("it plays without the skips", planner(pool, null, blockSize = 10).next())
        assertNull("and not after them", planner(pool, DjContext(earlySkips = { 3 }), blockSize = 10).next())
        assertNotNull(
            "and unknown skips are not early skips",
            planner(pool, DjContext(earlySkips = { null }), blockSize = 10).next(),
        )
    }

    @Test
    fun `a set that has run long starts no new block`() {
        val pool = mixedMoods()
        assertNull("46 minutes in", planner(pool, DjContext(elapsedMs = { 46L * 60_000 })).next())
        assertNotNull("10 minutes in", planner(pool, DjContext(elapsedMs = { 10L * 60_000 })).next())
        assertNotNull("elapsed unknown", planner(pool, DjContext(elapsedMs = { null })).next())
        assertNotNull("no elapsed reading at all", planner(pool, null).next())
    }

    // ── The place ───────────────────────────────────────────────────────────

    @Test
    fun `a place he only plays one kind of thing at opens with it`() {
        val pool = mixedMoods()
        val counts = themeCounts(pool, DjContext(placeTheme = "mood:PARTY"), hour = 20, seeds = 24)
        assertEquals("the place's theme: $counts", "mood:PARTY", counts.maxByOrNull { it.value }!!.key)
        // By day the place still lifts it, without owning the hour the way it does at home in the evening.
        val elsewhere = themeCounts(pool, DjContext(placeTheme = "mood:PARTY"), hour = 10, seeds = 24)
        val without = themeCounts(pool, null, hour = 10, seeds = 24)
        assertTrue(
            "at another hour it lifts it: $elsewhere against $without",
            (elsewhere["mood:PARTY"] ?: 0) > (without["mood:PARTY"] ?: 0),
        )
    }

    @Test
    fun `a place he knows leans familiar and a place he does not leans new`() {
        val familiar = (1..20).map { track("f$it", "Familiar $it", "Chill Song f$it") }
        val fresh = (1..20).map { track("n$it", "New $it", "Chill Song n$it", plays = 0) }
        val pool = familiar + fresh
        fun newCount(context: DjContext?): Int {
            val b = planner(pool, context, blockSize = 12).next()
            assertNotNull(b)
            return b!!.tracks.count { it.plays == 0 }
        }
        val plain = newCount(null)
        val known = newCount(DjContext(placeFamiliar = 0.9))
        val unknownPlace = newCount(DjContext(placeFamiliar = 0.1))
        assertTrue("known place: $known new against $plain", known < plain)
        assertTrue("unknown place: $unknownPlace new against $plain", unknownPlace > plain)
    }

    @Test
    fun `a request is not moved by the moment`() {
        val pool = (1..6).map { track("a$it", "Radiohead") } + (1..6).map { track("b$it", "Portishead") }
        val request = DjRequest(text = "radiohead", artist = "Radiohead")
        val moment = DjContext(
            elapsedMs = { 60L * 60_000 },
            route = DjContext.Route.CAR,
            charging = true,
            themesHere = mapOf("mood:PARTY" to 5),
            placeTheme = "mood:PARTY",
            placeFamiliar = 0.1,
            earlySkips = { 3 },
        )
        val block = planner(pool, moment, hour = 23, request = request).next()
        assertNotNull(block)
        assertEquals("the ask, not the moment", DjTheme.ByArtist("Radiohead"), block!!.theme)
        assertTrue(block.tracks.all { it.leadArtist.equals("Radiohead", ignoreCase = true) })
    }

    @Test
    fun `a request for a short artist still plays after a set that has run long`() {
        // The short-artist path and the long-set rule have to hold at once: the ask wins, because he
        // said what he wants to hear, and the two songs are still two songs.
        val pool = (1..2).map { track("s$it", "Sushin Shyam", plays = 1) } +
            (1..8).map { track("o$it", "Other $it", plays = 1) }
        val request = DjRequest(text = "sushin shyam", artist = "Sushin Shyam")
        val block = planner(pool, DjContext(elapsedMs = { 60L * 60_000 }), request = request).next()
        assertNotNull(block)
        assertEquals(2, block!!.tracks.size)
        assertTrue(block.tracks.all { it.leadArtist == "Sushin Shyam" })
    }

    // ── The language already in settings ────────────────────────────────────

    @Test
    fun `a song tagged in the settings language is preferred`() {
        val malayalam = (1..6).map { track("m$it", "Mal $it", "Energy Rock m$it", language = "ml") }
        val english = (1..6).map { track("g$it", "Eng $it", "Chill Song g$it", language = "en") }
        val pool = malayalam + english
        // The language is a tenth of the score, so it leans rather than decides: the ml-tagged theme is
        // chosen more often when the settings are in ml than when they are in en.
        val inMalayalam = themeCounts(pool, DjContext(language = "ml"), hour = 15, seeds = 24)
        val inEnglish = themeCounts(pool, DjContext(language = "en"), hour = 15, seeds = 24)
        assertTrue(
            "ml songs chosen in ml: $inMalayalam against $inEnglish",
            (inMalayalam["mood:ENERGY"] ?: 0) > (inEnglish["mood:ENERGY"] ?: 0),
        )
    }

    @Test
    fun `a language setting with no tags on the songs changes nothing`() {
        val pool = mixedMoods()
        for (seed in 1L..6L) {
            assertEquals(
                "seed $seed",
                blocks(pool, null, seed = seed),
                blocks(pool, DjContext(language = "ml"), seed = seed),
            )
        }
    }
}
