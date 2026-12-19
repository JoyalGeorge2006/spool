package com.music.bitchord.data

import com.music.bitchord.data.model.*
import kotlinx.coroutines.CancellationException

val TopPick.isPreparedStation: Boolean
    get() = kind == TopPickKind.PERSONAL_STATION || kind == TopPickKind.DISCOVERY_STATION ||
        kind == TopPickKind.MOOD || kind.isSpeedDialQueue

/** The Speed dial tiles with no cover of their own: they show the first songs' covers. */
val TopPickKind.isSpeedDialQueue: Boolean
    get() = this == TopPickKind.DAILY || this == TopPickKind.RANDOM_DAILY ||
        this == TopPickKind.FRESH || this == TopPickKind.REPLAY_DAILY

/** The tiles whose queue starts on a different song every tap. */
val TopPickKind.shufflesOnTap: Boolean
    get() = this == TopPickKind.RANDOM_DAILY || this == TopPickKind.MOOD ||
        this == TopPickKind.FRESH || this == TopPickKind.REPLAY_DAILY

/** A metadata-only preview. Does not download audio or change playback. */
suspend fun prepareStationArtwork(
    pick: TopPick,
    load: suspend (TopPick) -> Result<List<Song>>,
): TopPick {
    if (!pick.isPreparedStation || pick.preparedSongs.isNotEmpty()) return pick
    val songs = try { load(pick).getOrNull().orEmpty().toList() }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { emptyList() }
    if (songs.isEmpty()) return pick.copy(images = emptyList())
    val want = if (pick.kind.isSpeedDialQueue) 4 else if (pick.kind == TopPickKind.MOOD) 1 else 3
    return pick.copy(images = chooseCovers(songs, want, chartRank = TopPicks::chartRank), preparedSongs = songs)
}

/**
 * The covers a tile draws, chosen rather than taken in the order they arrived.
 *
 * Album first, then artist, then the listener's own chart, then the queue's own
 * order. A collage that took four songs off one album read as one cover
 * repeated four times, and a mood tile took whichever cover the shuffle put
 * first, so this is the one place a cover is picked. A cover already known to
 * be a flat near-white or near-black block sorts last: it makes a grey hole of a
 * tile however new it is.
 *
 * [usedCovers] and [usedArtists] are what the rest of the row is already
 * showing, so a single-cover tile can avoid repeating a neighbour. A collage
 * never takes two cells from one album, at any pass.
 */
internal fun chooseCovers(
    songs: List<Song>,
    want: Int,
    usedCovers: Set<String> = emptySet(),
    usedArtists: Set<String> = emptySet(),
    chartRank: (String) -> Int = { Int.MAX_VALUE },
): List<String> {
    if (want <= 0) return emptyList()
    val seen = HashSet<String>()
    val candidates = songs.mapIndexedNotNull { index, song ->
        val url = usableCover(song.thumbnailUrl) ?: return@mapIndexedNotNull null
        if (!seen.add(url)) return@mapIndexedNotNull null
        Candidate(
            url = url,
            album = song.albumId ?: song.albumName?.lowercase() ?: url,
            artist = song.artist.trim().lowercase(),
            rank = chartRank(song.videoId),
            order = index,
        )
    }
    val ranked = candidates.sortedWith(
        compareBy<Candidate>({ if (CoverPalette.isFlat(it.url)) 1 else 0 }, { it.rank }, { it.order }),
    )
    val chosen = mutableListOf<Candidate>()
    val albums = HashSet<String>()
    val artists = HashSet<String>()
    val strictAlbums = want > 1
    // Pass 0 wants a new album, a new artist and a cover the row is not using.
    // Pass 1 gives up the artist rule, pass 2 gives up the row's covers. The
    // album rule holds in all three, because that is the one that shows.
    for (pass in 0..2) {
        for (candidate in ranked) {
            if (chosen.size >= want) break
            if (chosen.any { it.url == candidate.url }) continue
            val freshAlbum = candidate.album !in albums
            val freshArtist = candidate.artist !in artists && candidate.artist !in usedArtists
            val free = candidate.url !in usedCovers
            val ok = when (pass) {
                0 -> (!strictAlbums || freshAlbum) && freshArtist && free
                1 -> (!strictAlbums || freshAlbum) && free
                else -> !strictAlbums || freshAlbum
            }
            if (!ok) continue
            chosen += candidate
            albums += candidate.album
            artists += candidate.artist
        }
    }
    return chosen.map { it.url }.take(want)
}

private class Candidate(
    val url: String,
    val album: String,
    val artist: String,
    val rank: Int,
    val order: Int,
)

private fun usableCover(url: String?): String? = url?.takeIf {
    it.startsWith("https://") || it.startsWith("http://") || it.startsWith("content://") || it.startsWith("file:")
}

/**
 * "Anirudh, Arijit +3": who is in a mix, from its first songs. Empty when the
 * songs carry no artist, so the tile falls back to its own line.
 */
fun artistLine(songs: List<Song>): String {
    val names = songs.take(12).map { it.artist.trim() }.filter { it.isNotEmpty() }.distinct()
    if (names.isEmpty()) return ""
    val shown = names.take(2)
    val more = names.size - shown.size
    return shown.joinToString(", ") + if (more > 0) " +$more" else ""
}

/**
 * Home's tiles are all built from the same few mixes, so the same song's cover
 * used to turn up on several tiles at once. Walking the tiles in order, each
 * one is now given its covers by [chooseCovers]: its own songs, scored for
 * album, then artist, then the listener's chart, avoiding the covers and the
 * artists the row has already shown. A tile whose own songs have nothing unused
 * left still repeats one rather than going blank. Daily, Fresh and Replay Daily
 * also get their artists as the quiet line.
 */
fun distinctCovers(picks: List<TopPick>): List<TopPick> {
    val usedCovers = HashSet<String>()
    val usedArtists = HashSet<String>()
    return picks.map { pick ->
        if (pick.preparedSongs.isEmpty() || pick.images.isEmpty()) return@map pick
        val want = pick.images.size
        val chosen = chooseCovers(pick.preparedSongs, want, usedCovers, usedArtists, TopPicks::chartRank)
            .ifEmpty { pick.images }
        usedCovers += chosen
        // Only the artists this tile actually shows count against the row: a
        // mood avoiding every artist in every other queue would have nothing
        // left to choose from.
        val artistOf = pick.preparedSongs.mapNotNull { song ->
            usableCover(song.thumbnailUrl)?.let { it to song.artist.trim().lowercase() }
        }.toMap()
        chosen.forEach { url -> artistOf[url]?.let { usedArtists += it } }
        val artists = if (
            pick.kind == TopPickKind.DAILY || pick.kind == TopPickKind.FRESH || pick.kind == TopPickKind.REPLAY_DAILY
        ) artistLine(pick.preparedSongs) else ""
        pick.copy(images = chosen, subtitle = artists.ifBlank { pick.subtitle })
    }
}
