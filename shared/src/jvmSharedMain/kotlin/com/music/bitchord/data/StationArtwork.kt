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
    val covers = songs.mapNotNull { it.thumbnailUrl?.takeIf { url ->
        url.startsWith("https://") || url.startsWith("http://") || url.startsWith("content://") || url.startsWith("file:")
    } }.distinct().take(if (pick.kind.isSpeedDialQueue) 4 else if (pick.kind == TopPickKind.MOOD) 1 else 3)
    return pick.copy(images = covers, preparedSongs = songs)
}

/**
 * The cover a station tile moves on to when the one it is showing fails, or null
 * when it has run out of covers.
 *
 * Null is the answer that keeps a tile from asking again: it stops here and says
 * so, rather than looping back to the first cover or walking past the end into a
 * request for nothing. Only a failure moves the tile on; nothing about time
 * does, which is what a cover that is merely slow needs.
 */
fun nextStationCoverIndex(images: List<String>, failedIndex: Int): Int? =
    (failedIndex + 1).takeIf { it in images.indices }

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
 * one now takes the first covers from its own songs that no earlier tile has
 * taken, and keeps its original number of covers. Only when a tile's own songs
 * have nothing unused left does it repeat one. Daily, Fresh and Replay Daily
 * also get their artists as the quiet line.
 */
fun distinctCovers(picks: List<TopPick>): List<TopPick> {
    val used = HashSet<String>()
    return picks.map { pick ->
        if (pick.preparedSongs.isEmpty() || pick.images.isEmpty()) return@map pick
        val want = pick.images.size
        val candidates = pick.preparedSongs.mapNotNull { usableCover(it.thumbnailUrl) }.distinct()
        val fresh = candidates.filter { it !in used }.take(want)
        val chosen = (fresh + candidates.filter { it !in fresh }).take(want).ifEmpty { pick.images }
        used += chosen
        val artists = if (
            pick.kind == TopPickKind.DAILY || pick.kind == TopPickKind.FRESH || pick.kind == TopPickKind.REPLAY_DAILY
        ) artistLine(pick.preparedSongs) else ""
        pick.copy(images = chosen, subtitle = artists.ifBlank { pick.subtitle })
    }
}
