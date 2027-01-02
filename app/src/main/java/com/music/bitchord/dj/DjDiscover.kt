package com.music.bitchord.dj

import com.music.bitchord.data.innertube.Innertube
import com.music.bitchord.data.innertube.InnertubeParser

/**
 * Songs the listener has never played, found on the radio of one they have.
 *
 * A discovery is a real song, and every field on it comes from the catalogue's own answer: the id the
 * player will play, the title, the artist, the album and the sleeve. The only things added here are the
 * two the model documents for a discovery - [DjTrack.discovery] to say it is new to them, and
 * [DjTrack.because] to say which artist it was found from, which is the reason the DJ gives for it.
 *
 * Nothing is guessed: a row without a playable id is dropped rather than repaired, and a failed call
 * returns an empty list so the DJ simply carries on without Discover. A set never waits on this.
 */
object DjDiscover {

    /** Up to [limit] songs from the radio of [seed], in the order the radio offers them. */
    suspend fun fromSeed(seed: DjTrack, limit: Int = 12): List<DjTrack> {
        if (seed.id.isBlank()) return emptyList()
        val response = runCatching { Innertube.next(seed.id) }.getOrNull() ?: return emptyList()
        val songs = runCatching { InnertubeParser.parseWatchQueue(response) }.getOrDefault(emptyList())
        val seedArtist = seed.leadArtist
        return songs.asSequence()
            .filter { it.videoId.isNotBlank() }
            // The radio opens with the seed itself and its neighbours; those are not discoveries.
            .filter { it.videoId != seed.id }
            .filter { !it.artist.equals(seed.artist, ignoreCase = true) }
            .distinctBy { it.videoId }
            .take(limit)
            .map { s ->
                DjTrack(
                    id = s.videoId,
                    title = s.title,
                    artist = s.artist.ifBlank { "—" },
                    album = s.albumName,
                    art = s.thumbnailUrl,
                    discovery = true,
                    because = seedArtist,
                )
            }
            .toList()
    }
}
