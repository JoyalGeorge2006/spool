package com.music.bitchord.data.model

/**
 * Taking one row out of a playlist page, and putting it back when YouTube
 * refuses.
 *
 * A removal is a one-tap action on a list the reader is looking at, so the row
 * goes out from under them straight away rather than after a round trip — the
 * same reason a rating and a save are written to the screen first. What makes
 * that safe is the other half: [Removed] carries the row and the position it
 * was taken from, so a refused request puts it back exactly where the reader
 * last saw it instead of at the end of the list.
 */
object PlaylistRowEdit {

    /** [songs] without the row, plus the row itself and where it used to be. */
    data class Removed(val songs: List<Song>, val song: Song, val index: Int)

    /** The list without [setVideoId]'s row, or null when that row isn't in [songs]. */
    fun remove(songs: List<Song>, setVideoId: String): Removed? {
        val index = songs.indexOfFirst { it.setVideoId == setVideoId }
        if (index < 0) return null
        return Removed(
            songs = songs.filterIndexed { position, _ -> position != index },
            song = songs[index],
            index = index,
        )
    }

    /**
     * [songs] with [removed]'s row back where it came from.
     *
     * A row that is already back — two removals of the same row, or a re-fetch
     * that arrived first — is left alone rather than added twice. An index past
     * the end of a list that shrank in the meantime goes to the end.
     */
    fun restore(songs: List<Song>, removed: Removed): List<Song> {
        if (songs.any { it.setVideoId == removed.song.setVideoId }) return songs
        val at = removed.index.coerceIn(0, songs.size)
        return songs.subList(0, at) + removed.song + songs.subList(at, songs.size)
    }
}
