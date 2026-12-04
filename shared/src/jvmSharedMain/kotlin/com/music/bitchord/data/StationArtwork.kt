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
