package com.music.bitchord.data

import com.music.bitchord.data.model.*
import kotlinx.coroutines.*
import kotlin.test.*

class StationArtworkTest {
    private fun song(id: String, art: String?) = Song(id, "Song $id", "Artist", art)
    private fun pick(kind: TopPickKind = TopPickKind.PERSONAL_STATION) = TopPick(kind, watch = WatchTarget("exact-target", "seed"))
    @Test fun previewUsesOnlyThisSnapshotAndTapDoesNotRefetch() = runBlocking {
        val queue = listOf(song("first", null), song("second", "https://art/640.jpg"), song("third", "https://art/other.jpg"))
        var calls = 0
        val initial = pick(TopPickKind.DISCOVERY_STATION).copy(exclude = listOf("heard"))
        val prepared = prepareStationArtwork(initial) { calls++; Result.success(queue) }
        assertEquals(listOf("https://art/640.jpg", "https://art/other.jpg"), prepared.images)
        assertEquals(queue, TopPicks.queue(prepared).getOrThrow())
        assertEquals(initial.watch, prepared.watch)
        assertEquals(initial.exclude, prepared.exclude)
        val again = prepareStationArtwork(prepared) { error("must not refetch") }
        assertSame(prepared, again)
        assertEquals(1, calls)
    }
    @Test fun failedPreparationClearsUnrelatedArtAndKeepsTarget() = runBlocking {
        val original = pick().copy(images = listOf("https://stale/art"))
        val result = prepareStationArtwork(original) { Result.failure(Exception("offline")) }
        assertTrue(result.images.isEmpty()); assertTrue(result.preparedSongs.isEmpty())
        assertEquals(original.watch, result.watch)
    }
    @Test fun noPhotoQueueStillRemainsPlayable() = runBlocking {
        val q = listOf(song("no-art", null))
        val p = prepareStationArtwork(pick()) { Result.success(q) }
        assertTrue(p.images.isEmpty()); assertEquals(q, TopPicks.queue(p).getOrThrow())
    }
    @Test fun refreshReplacesQueueAndCoverTogether() = runBlocking {
        val a = prepareStationArtwork(pick()) { Result.success(listOf(song("a", "https://art/a"))) }
        val b = prepareStationArtwork(pick()) { Result.success(listOf(song("b", "https://art/b"))) }
        assertEquals("a", a.preparedSongs.first().videoId); assertEquals("b", b.preparedSongs.first().videoId)
        assertEquals(listOf("https://art/b"), b.images)
    }
    @Test fun duplicateAndInvalidCoversAreBounded() = runBlocking {
        val q = listOf(song("0", "bad")) + (1..6).map { song("$it", "https://art/${it/2}") }
        val p = prepareStationArtwork(pick()) { Result.success(q) }
        assertEquals(3, p.images.size); assertEquals(p.images.distinct(), p.images)
        assertEquals(q, p.preparedSongs)
    }
    @Test fun cancellationIsNotConvertedIntoFallback() = runBlocking<Unit> {
        assertFailsWith<CancellationException> { prepareStationArtwork(pick()) { throw CancellationException("cancel") } }
    }
    @Test fun nonStationPhotosAndBehaviorAreUntouched() = runBlocking {
        val p = pick(TopPickKind.FEATURED_ARTIST).copy(images = listOf("https://artist"))
        assertSame(p, prepareStationArtwork(p) { error("no extra requests") })
    }
    @Test fun persistedPreviewCannotLieAboutANewQueue() = runBlocking {
        val p = prepareStationArtwork(pick()) { Result.success(listOf(song("a", "https://art/a"))) }
        val text = TopPicks.encode(TopPicks.Stored(null, "slot", listOf(p), emptyMap()))
        assertFalse(text.contains("preparedSongs"))
        val restored = TopPicks.decode(text)!!.picks.single()
        assertTrue(restored.images.isEmpty()); assertTrue(restored.preparedSongs.isEmpty())
        assertEquals(p.watch, restored.watch)
    }
}

class SpeedDialCoversTest {
    private fun song(id: String, artist: String, art: String?) = Song(id, "Song $id", artist, art)
    private fun dial(kind: TopPickKind, songs: List<Song>, n: Int) =
        TopPick(kind, images = songs.mapNotNull { it.thumbnailUrl }.take(n), preparedSongs = songs)

    @Test fun eachTileTakesCoversNoEarlierTileHas() {
        val shared = (1..8).map { song("s$it", "A$it", "https://art/$it") }
        val a = dial(TopPickKind.DAILY, shared, 4)
        val b = dial(TopPickKind.FRESH, shared, 4)
        val out = distinctCovers(listOf(a, b))
        assertEquals(4, out[0].images.size)
        assertEquals(4, out[1].images.size)
        assertTrue(out[0].images.intersect(out[1].images.toSet()).isEmpty())
    }

    @Test fun aTileWithNothingUnusedLeftKeepsItsCoverCount() {
        val few = (1..4).map { song("s$it", "A", "https://art/$it") }
        val out = distinctCovers(listOf(dial(TopPickKind.DAILY, few, 4), dial(TopPickKind.REPLAY_DAILY, few, 4)))
        assertEquals(4, out[1].images.size)
    }

    @Test fun picksWithoutPreparedSongsAreUntouched() {
        val p = TopPick(TopPickKind.FEATURED_ARTIST, images = listOf("https://artist"))
        assertSame(p, distinctCovers(listOf(p)).single())
    }

    @Test fun artistLineNamesTwoAndCountsTheRest() {
        val songs = listOf("A", "B", "C", "D", "A").mapIndexed { i, n -> song("$i", n, null) }
        assertEquals("A, B +2", artistLine(songs))
        assertEquals("A", artistLine(listOf(song("1", "A", null), song("2", "A", null))))
        assertEquals("", artistLine(listOf(song("1", " ", null))))
    }

    @Test fun onlyDailyFreshAndReplayGetArtistLines() {
        val songs = (1..6).map { song("s$it", "Artist $it", "https://art/$it") }
        val out = distinctCovers(
            listOf(
                dial(TopPickKind.DAILY, songs, 4),
                dial(TopPickKind.RANDOM_DAILY, songs, 4),
            ),
        )
        assertTrue(out[0].subtitle.startsWith("Artist 1"))
        assertEquals("", out[1].subtitle)
    }

    @Test fun moodsFreshAndReplayShuffleOnTapButDailyAndStationsDoNot() = kotlinx.coroutines.runBlocking {
        val songs = (1..40).map { song("s$it", "A", "https://art/$it") }
        for (kind in listOf(TopPickKind.MOOD, TopPickKind.FRESH, TopPickKind.REPLAY_DAILY)) {
            val p = TopPick(kind, preparedSongs = songs, images = listOf("https://art/1"))
            val q = TopPicks.queue(p).getOrThrow()
            assertEquals(songs.map { it.videoId }.toSet(), q.map { it.videoId }.toSet())
            assertTrue(kind.shufflesOnTap)
        }
        for (kind in listOf(TopPickKind.DAILY, TopPickKind.PERSONAL_STATION, TopPickKind.DISCOVERY_STATION)) {
            assertFalse(kind.shufflesOnTap)
        }
        val daily = TopPick(TopPickKind.DAILY, preparedSongs = songs, images = listOf("https://art/1"))
        assertEquals(songs, TopPicks.queue(daily).getOrThrow())
    }

    @Test fun aSingleLoadedCoverIsNotCopiedOntoEveryTile() {
        val own = TopPick(TopPickKind.DAILY, images = listOf("https://art/1"))
        val others = listOf(TopPickKind.FRESH, TopPickKind.REPLAY_DAILY, TopPickKind.RANDOM_DAILY).map { TopPick(it) } +
            listOf(TopPickMood.FEEL_GOOD, TopPickMood.CHILL).map { TopPick(TopPickKind.MOOD, mood = it) }
        val out = TopPicks.fillCovers(listOf(own) + others, listOf("https://art/1"))
        assertEquals(listOf("https://art/1"), out[0].images)
        assertTrue(out.drop(1).all { it.images.isEmpty() })
    }

    @Test fun borrowedCoversStayDistinctWhileThePoolHasMore() {
        val pool = (1..6).map { "https://art/$it" }
        val tiles = listOf(TopPickKind.MOOD, TopPickKind.MOOD, TopPickKind.MOOD).map { TopPick(it, mood = TopPickMood.CHILL) }
        val out = TopPicks.fillCovers(tiles, pool)
        assertEquals(3, out.map { it.images.first() }.distinct().size)
    }

    @Test fun theTileTheSongCameFromIsMarkedAndNothingElseIs() {
        val fromDaily = Song("a", "Song", "Artist", null, radioName = "Daily")
        assertTrue(isPlayingMix(playingMixLabel(fromDaily), "Daily"))
        assertFalse(isPlayingMix(playingMixLabel(fromDaily), "Fresh"))
    }

    @Test fun aSongFromSearchMarksNoTile() {
        val searched = Song("b", "Song", "Artist", null)
        assertNull(playingMixLabel(searched))
        assertNull(playingMixLabel(null))
        assertFalse(isPlayingMix(playingMixLabel(searched), "Daily"))
        assertFalse(isPlayingMix(playingMixLabel(Song("c", "S", "A", null, radioName = "  ")), "Daily"))
    }
}
