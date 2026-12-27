package com.music.bitchord.data.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The two halves of an optimistic playlist removal: the row goes out straight
 * away, and a refused request puts it back where it was. The failure case is
 * the one that matters — a rollback that loses the row is worse than the wait
 * it replaced.
 */
class PlaylistRowEditTest {

    private fun song(videoId: String, setVideoId: String? = null) = Song(
        videoId = videoId,
        title = "Track $videoId",
        artist = "Artist",
        thumbnailUrl = null,
        setVideoId = setVideoId,
    )

    private val songs = listOf(
        song("a", "set-a"),
        song("b", "set-b"),
        song("c", "set-c"),
        song("d", "set-d"),
    )

    @Test
    fun removeTakesTheRowOutAndRemembersWhereItWas() {
        val removed = PlaylistRowEdit.remove(songs, "set-c")!!

        assertEquals(listOf("a", "b", "d"), removed.songs.map { it.videoId })
        assertEquals("c", removed.song.videoId)
        assertEquals(2, removed.index)
    }

    @Test
    fun removeOfARowThatIsNotThereChangesNothing() {
        assertNull(PlaylistRowEdit.remove(songs, "set-missing"))
        assertNull(PlaylistRowEdit.remove(songs, ""))
    }

    @Test
    fun restorePutsTheRowBackAtTheSamePosition() {
        val removed = PlaylistRowEdit.remove(songs, "set-b")!!
        val back = PlaylistRowEdit.restore(removed.songs, removed)

        assertEquals(songs.map { it.videoId }, back.map { it.videoId })
        assertEquals(1, back.indexOfFirst { it.videoId == "b" })
    }

    @Test
    fun aFailedRemovalLeavesTheListExactlyAsItWas() {
        // What the ViewModel does when YouTube refuses: remove for the screen,
        // then restore from the same record.
        val before = songs.map { it.videoId }
        for (setVideoId in listOf("set-a", "set-b", "set-c", "set-d")) {
            val removed = PlaylistRowEdit.remove(songs, setVideoId)!!
            val rolledBack = PlaylistRowEdit.restore(removed.songs, removed)
            assertEquals(before, rolledBack.map { it.videoId }, "rollback of $setVideoId")
        }
    }

    @Test
    fun restoreOfARowAlreadyBackDoesNotAddItTwice() {
        val removed = PlaylistRowEdit.remove(songs, "set-a")!!
        // A re-fetch that landed first, or a second rollback of the same tap.
        val back = PlaylistRowEdit.restore(songs, removed)

        assertEquals(songs.map { it.videoId }, back.map { it.videoId })
    }

    @Test
    fun restorePastTheEndOfAShorterListGoesToTheEnd() {
        val removed = PlaylistRowEdit.remove(songs, "set-d")!!
        val shrank = listOf(song("a", "set-a"))

        val back = PlaylistRowEdit.restore(shrank, removed)

        assertEquals(listOf("a", "d"), back.map { it.videoId })
    }

    @Test
    fun twoRemovalsInARowRollBackIndependently() {
        val first = PlaylistRowEdit.remove(songs, "set-b")!!
        val second = PlaylistRowEdit.remove(first.songs, "set-c")!!

        // Both refused, answered in the order the user tapped.
        val afterSecond = PlaylistRowEdit.restore(second.songs, second)
        val afterFirst = PlaylistRowEdit.restore(afterSecond, first)

        assertEquals(songs.map { it.videoId }, afterFirst.map { it.videoId })
    }
}
