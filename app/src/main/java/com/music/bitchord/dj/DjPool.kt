package com.music.bitchord.dj

import android.content.Context
import com.music.bitchord.data.LikeState
import com.music.bitchord.data.LocalMediaRepository
import com.music.bitchord.data.OfflinePlaylists
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.stats.ListeningStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * The songs the DJ can choose from: everything this phone has played, everything downloaded, the
 * local files, and the listener's own lists and likes. Nothing here asks a server or an account.
 *
 * This is Auden's pool with Spool's sources: Auden reads its own database and its own playlist
 * store, where Spool has [LocalMediaRepository] and [OfflinePlaylists]. Auden's track rows carry a
 * year, a genre and a track number, which Spool's [Song] does not, so decade, genre and album-order
 * sets are only as good as what the listening record knows.
 */
object DjPool {
    /** Enough variety for any theme, and cheap enough to group on a phone. */
    const val CAP = 3_000

    /** Plays that make a file kept only on the phone part of the listener's rotation. */
    const val LOCAL_MIN_PLAYS = 5

    class Loaded(val tracks: List<DjTrack>, val songs: Map<String, Song>)

    suspend fun load(context: Context): Loaded = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val cutoff = LocalDate.now().minusDays(30).toString()
        val heard = runCatching { ListeningStats.heardTracks() }.getOrDefault(emptyList()).associateBy { it.id }
        val songs = HashMap<String, Song>()
        val byId = LinkedHashMap<String, DjTrack>()

        fun plays30Of(id: String): Int =
            heard[id]?.days?.filterKeys { it >= cutoff }?.values?.sumOf { it.plays } ?: 0

        fun put(song: Song, playlist: String? = null) {
            val id = song.videoId.takeIf { it.isNotBlank() } ?: song.localUri ?: return
            // A song the listener thumbed down is never the DJ's to play, whatever else it has.
            if (LikeState.isDisliked(id)) return
            val entry = heard[id]
            val existing = byId[id]
            if (existing != null) {
                if (playlist != null && playlist !in existing.playlists) {
                    byId[id] = existing.copy(playlists = existing.playlists + playlist)
                }
                songs.putIfAbsent(id, song)
                return
            }
            byId[id] = DjTrack(
                id = id,
                title = song.title,
                artist = song.artist.ifBlank { "—" },
                album = song.albumName,
                art = song.thumbnailUrl,
                localUri = song.localUri,
                plays = entry?.plays ?: 0,
                plays30 = plays30Of(id),
                lastPlayedAt = entry?.last ?: 0L,
                playlists = listOfNotNull(playlist),
                liked = LikeState.overrides.value[id] == LikeStatus.LIKE,
            )
            songs[id] = song
        }

        // What the phone has played, which is the only taste there is.
        heard.values.forEach { entry ->
            if (entry.title.isBlank() || entry.artist.isBlank()) return@forEach
            if (LikeState.isDisliked(entry.id)) return@forEach
            val isFile = entry.id.startsWith("content://") || entry.id.startsWith("file://")
            if (isFile && entry.plays < LOCAL_MIN_PLAYS) return@forEach
            byId[entry.id] = DjTrack(
                id = entry.id,
                title = entry.title,
                artist = entry.artist,
                album = entry.album,
                art = entry.art,
                localUri = entry.id.takeIf { isFile },
                plays = entry.plays,
                plays30 = plays30Of(entry.id),
                lastPlayedAt = entry.last,
            )
            songs[entry.id] = Song(
                videoId = entry.id,
                title = entry.title,
                artist = entry.artist,
                thumbnailUrl = entry.art,
                albumName = entry.album,
                artistId = entry.artistId,
                localUri = entry.id.takeIf { isFile },
            )
        }

        // Downloads: the DJ works offline as well as it does online.
        runCatching { LocalMediaRepository.getDownloadedSongs(app) }.getOrDefault(emptyList()).forEach { put(it) }
        // Files the listener keeps on the phone. Only ones they come back to: a stray file is not a set.
        runCatching { LocalMediaRepository.getLocalMusic(app) }.getOrDefault(emptyList()).forEach { song ->
            val id = song.videoId.takeIf { it.isNotBlank() } ?: song.localUri ?: return@forEach
            if ((heard[id]?.plays ?: 0) >= LOCAL_MIN_PLAYS) put(song)
        }
        // The listener's own lists: curated on purpose, so their songs are the DJ's to play.
        runCatching {
            OfflinePlaylists.playlists.value.forEach { playlist ->
                playlist.songs.forEach { put(it, playlist.title) }
            }
        }
        // Likes, whether or not they have been played here yet.
        runCatching {
            OfflinePlaylists.playlists.value.firstOrNull { it.isLiked }?.songs.orEmpty().forEach { put(it) }
        }

        val capped = byId.values
            // Asked again here, because the pool is built over a second or more and a dislike can
            // land while it is being built.
            .filterNot { LikeState.isDisliked(it.id) }
            .sortedByDescending { it.plays * 2 + it.plays30 * 3 + (if (it.localUri != null) 1 else 0) }
            .take(CAP)
        Loaded(capped, songs)
    }
}
