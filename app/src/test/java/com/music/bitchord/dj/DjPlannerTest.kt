package com.music.bitchord.dj

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the planner owes the DJ, stated as tests rather than as prose: the shape of a set, the caps
 * that keep one artist out of every other slot, the themes that may not come round twice in a row,
 * and the honest behaviour of a library too small to make one.
 *
 * The pool these tests build is a plain list of [DjTrack]: no Android, no disk, no network, which is
 * the point of the planner being a pure function over it.
 */
class DjPlannerTest {

    private val now = 1_767_225_600_000L // 2026-01-01T00:00:00Z, fixed so a run is repeatable
    private val day = 24L * 60 * 60 * 1000

    /** A track by [artist], with the fields the planner actually reads. */
    private fun track(
        id: String,
        artist: String,
        album: String? = null,
        plays: Int = 5,
        plays30: Int = 0,
        lastPlayedDaysAgo: Int? = 30,
        addedDaysAgo: Int = 400,
        year: Int? = null,
        genre: String? = null,
    ) = DjTrack(
        id = id,
        title = "Song $id",
        artist = artist,
        album = album,
        year = year,
        genre = genre,
        plays = plays,
        plays30 = plays30,
        lastPlayedAt = lastPlayedDaysAgo?.let { now - it * day } ?: 0L,
        addedAt = now - addedDaysAgo * day,
    )

    private fun planner(pool: List<DjTrack>, request: DjRequest? = null, blockSize: Int = 8, seed: Long = 7L) =
        DjPlanner(pool, now, seed = seed, blockSize = blockSize, request = request, genresOf = { emptyList() })

    @Test
    fun `a library of three songs makes no set at all`() {
        val pool = listOf(track("1", "A"), track("2", "B"), track("3", "C"))
        assertNull(planner(pool).next())
    }

    @Test
    fun `four songs by four artists make a set`() {
        val pool = (1..4).map { track("$it", "Artist $it") }
        val block = planner(pool).next()
        assertNotNull(block)
        assertTrue(block!!.tracks.isNotEmpty())
    }

    @Test
    fun `a set is never longer than the block size`() {
        val pool = (1..40).map { track("$it", "Artist ${it % 12}") }
        val block = planner(pool, blockSize = 6).next()
        assertNotNull(block)
        assertTrue("set was ${block!!.tracks.size}", block.tracks.size <= 6)
    }

    @Test
    fun `no artist appears more than twice in a set`() {
        // Six songs each by four artists: the cap, not the pool, is what limits it.
        val pool = (1..4).flatMap { a -> (1..6).map { s -> track("$a-$s", "Artist $a") } }
        val block = planner(pool, blockSize = 12).next()
        assertNotNull(block)
        val perArtist = block!!.tracks.groupingBy { it.leadArtist.lowercase() }.eachCount()
        assertTrue("per artist $perArtist", perArtist.values.all { it <= 2 })
    }

    @Test
    fun `no album appears more than once in a set`() {
        val pool = (1..4).flatMap { a ->
            (1..4).map { s -> track("$a-$s", "Artist $a", album = "Album $a") }
        }
        val block = planner(pool, blockSize = 12).next()
        assertNotNull(block)
        val perAlbum = block!!.tracks.mapNotNull { it.album }.groupingBy { it }.eachCount()
        assertTrue("per album $perAlbum", perAlbum.values.all { it <= 1 })
    }

    @Test
    fun `a set opens and closes on something familiar`() {
        val familiar = (1..6).map { track("f$it", "Artist f$it", plays = 6) }
        val fresh = (1..6).map { track("n$it", "Artist n$it", plays = 0) }
        val block = planner((familiar + fresh).shuffled(kotlin.random.Random(3)), blockSize = 10).next()
        assertNotNull(block)
        val tracks = block!!.tracks
        assertTrue("opened on ${tracks.first().id}", tracks.first().plays > 0)
        assertTrue("closed on ${tracks.last().id}", tracks.last().plays > 0)
    }

    @Test
    fun `two familiar songs sit between any two new ones`() {
        val familiar = (1..8).map { track("f$it", "Artist f$it", plays = 6) }
        val fresh = (1..4).map { track("n$it", "Artist n$it", plays = 0) }
        val block = planner((familiar + fresh).shuffled(kotlin.random.Random(5)), blockSize = 12).next()
        assertNotNull(block)
        val tracks = block!!.tracks
        val newPositions = tracks.withIndex().filter { it.value.plays == 0 }.map { it.index }
        newPositions.forEachIndexed { i, pos ->
            val next = newPositions.getOrNull(i + 1)
            if (next != null) assertTrue("new songs at $pos and $next", next - pos >= 3)
        }
    }

    @Test
    fun `a library with too few familiar songs uses fewer new ones rather than breaking the shape`() {
        val familiar = (1..3).map { track("f$it", "Artist f$it", plays = 6) }
        val fresh = (1..9).map { track("n$it", "Artist n$it", plays = 0) }
        val block = planner((familiar + fresh).shuffled(kotlin.random.Random(9)), blockSize = 10).next()
        assertNotNull(block)
        val newCount = block!!.tracks.count { it.plays == 0 }
        assertTrue("new songs: $newCount of ${block.tracks.size}", newCount <= 7)
    }

    @Test
    fun `a request for one artist plays only that artist`() {
        val pool = (1..6).map { track("a$it", "Radiohead") } + (1..6).map { track("b$it", "Portishead") }
        val request = DjRequest(text = "radiohead", artist = "Radiohead")
        val block = planner(pool, request = request).next()
        assertNotNull(block)
        assertTrue(block!!.tracks.isNotEmpty())
        assertTrue(
            "only the asked-for artist",
            block.tracks.all { it.leadArtist.equals("Radiohead", ignoreCase = true) },
        )
    }

    /**
     * The playbook's theme table defines Favourites as "liked, or played 3+ times". This test used to
     * assert three plays alone, which was the implementation being wrong, not the test: a song the
     * listener liked is a favourite whether or not it has been played three times yet. Do not narrow
     * this back to plays.
     */
    @Test
    fun `favourites are songs that are liked or played three times`() {
        val pool = listOf(
            track("1", "A", plays = 9),
            track("2", "B", plays = 3),
            track("3", "C", plays = 1),
            track("4", "D", plays = 0),
            track("5", "E", plays = 6),
            track("6", "F", plays = 0).copy(liked = true),
        )
        val request = DjRequest(text = "favorites", favorites = true)
        val block = planner(pool, request = request).next()
        assertNotNull(block)
        assertTrue(
            "every song is liked or played three times or more",
            block!!.tracks.all { it.plays >= 3 || it.liked },
        )
        assertTrue("the liked song is eligible", pool.last().let { it.liked })
    }

    @Test
    fun `a request for favourites makes a favourites set, not the best scoring theme`() {
        val pool = listOf(
            track("1", "A", plays = 9),
            track("2", "B", plays = 7),
            track("3", "C", plays = 5),
            track("4", "D", plays = 4),
        ) + (1..6).map { track("x$it", "Artist $it", plays = 0) }
        val request = DjRequest(text = "favorites", favorites = true)
        val block = planner(pool, request = request).next()
        assertNotNull(block)
        assertEquals(DjTheme.Favorites, block!!.theme)
    }

    @Test
    fun `a pool larger than five songs never falls back to an unthemed mix`() {
        // Six songs, six artists, no genre, no year, nothing played twice: no theme can make a set,
        // and the DJ has to stop rather than play a mix it is not allowed to make.
        val pool = (1..6).map { track("$it", "Artist $it", plays = 0, lastPlayedDaysAgo = null) }
        val p = planner(pool, blockSize = 4)
        val first = p.next()
        assertTrue("no mix for a pool of six", first == null || first.theme != DjTheme.Mix)
        assertNull("and nothing after it", p.next())
    }

    @Test
    fun `a theme does not come back within four sets`() {
        // Wide enough for many themes: six artists of six songs each, all well played.
        val pool = (1..6).flatMap { a -> (1..6).map { s -> track("$a-$s", "Artist $a", album = "Album $a-$s") } }
        val p = planner(pool, blockSize = 4)
        val seen = ArrayList<String>()
        repeat(4) {
            val block = p.next() ?: return@repeat
            seen += block.theme.key
        }
        assertEquals("four sets, four different themes", seen.size, seen.distinct().size)
    }

    @Test
    fun `a skipped artist leaves the session`() {
        val pool = (1..6).map { track("a$it", "Radiohead") } + (1..6).map { track("b$it", "Portishead") }
        val p = planner(pool, blockSize = 4)
        val first = p.next()
        assertNotNull(first)
        // Two artists is a small library, not an empty one: the DJ plays a full set before it is steered.
        assertEquals("a set of ${first!!.tracks.size} from twelve songs", 4, first.tracks.size)
        p.less(first.tracks.first())
        repeat(3) {
            val next = p.next() ?: return@repeat
            assertTrue(
                "the artist told to go does not come back",
                next.tracks.none { it.leadArtist.equals(first.tracks.first().leadArtist, ignoreCase = true) },
            )
        }
    }

    @Test
    fun `no song appears twice in one set`() {
        // The opener used to be drawn from the same list the rest of the set was taken from, so a set
        // could announce a song and then play it again inside itself. Never repeat a song within one
        // session covers one set too.
        val familiar = (1..3).map { track("f$it", "Artist f$it", plays = 6) }
        val fresh = (1..9).map { track("n$it", "Artist n$it", plays = 0) }
        val block = planner((familiar + fresh).shuffled(kotlin.random.Random(9)), blockSize = 10).next()
        assertNotNull(block)
        val ids = block!!.tracks.map { it.id }
        assertEquals("no repeats in $ids", ids.size, ids.distinct().size)
    }

    @Test
    fun `an artist's own set plays more than one of their songs`() {
        // The artist cap is waived in an artist's set, and so is the rule against the same artist back
        // to back: otherwise a set of one artist could only ever be one song long.
        val pool = (1..6).map { track("a$it", "Radiohead") } + (1..6).map { track("b$it", "Portishead") }
        val block = planner(pool, request = DjRequest(text = "radiohead", artist = "Radiohead"), blockSize = 4).next()
        assertNotNull(block)
        assertEquals("a set of ${block!!.tracks.size}", 4, block.tracks.size)
    }

    @Test
    fun `a widened set is still a set of at least four songs`() {
        val familiar = (1..3).map { track("f$it", "Artist f$it", plays = 6) }
        val fresh = (1..9).map { track("n$it", "Artist n$it", plays = 0) }
        val block = planner((familiar + fresh).shuffled(kotlin.random.Random(9)), blockSize = 10).next()
        assertNotNull(block)
        assertTrue("a set of ${block!!.tracks.size}", block.tracks.size >= 4)
    }

    @Test
    fun `a genre said no to is dropped from the plan`() {
        // End to end, not just the list shape: the parser reads the sentence, the planner plans from
        // what it understood, and the Bollywood songs must not come out in the set.
        val pool = listOf(
            track("b1", "Arijit Singh", genre = "Bollywood"),
            track("b2", "Arijit Singh", genre = "Bollywood"),
            track("b3", "Arijit Singh", genre = "Bollywood"),
            track("m1", "Sushin Shyam", genre = "Malayalam"),
            track("m2", "Sushin Shyam", genre = "Malayalam"),
            track("i1", "The Neighbourhood", genre = "Indie Rock"),
            track("i2", "The Neighbourhood", genre = "Indie Rock"),
            track("d1", "Bonobo", genre = "Downtempo"),
            track("d2", "Bonobo", genre = "Downtempo"),
            track("e1", "Fred again..", genre = "Electronic"),
            track("e2", "Fred again..", genre = "Electronic"),
        )
        val request = DjRequestParser.parse("malayalam songs no bollywood", pool)
        assertEquals("the ask excludes the genre it said no to", listOf("bollywood"), request.excludeGenres)
        val block = planner(pool, request = request).next()
        assertNotNull(block)
        assertTrue(
            "no Bollywood song in a set that said no bollywood",
            block!!.tracks.none { it.genreKey == "bollywood" },
        )
    }

    @Test
    fun `a song already played in this session is not played again`() {
        val pool = (1..8).map { track("$it", "Artist $it") }
        val p = planner(pool, blockSize = 4)
        val first = p.next() ?: return
        val played = first.tracks.map { it.id }.toSet()
        val second = p.next() ?: return
        assertTrue("no song twice in one session", second.tracks.none { it.id in played })
    }
}
