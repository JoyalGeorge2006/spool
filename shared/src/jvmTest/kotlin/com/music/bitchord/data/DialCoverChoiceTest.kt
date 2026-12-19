package com.music.bitchord.data

import com.music.bitchord.data.model.*
import kotlin.test.*

/**
 * How a dial's covers are chosen. The rules these pin down are the ones a tile
 * shows: a collage never repeats an album, a mood does not repeat a neighbour's
 * artist, a cover known to be a flat block sorts last, and no two tiles in a row
 * share a cell while the pool has one going spare.
 */
class DialCoverChoiceTest {
    private fun song(id: String, album: String, artist: String, art: String? = "https://art/$id") =
        Song(id, "Song $id", artist, art, albumName = album)

    @Test fun aCollageNeverTakesTwoCellsFromOneAlbum() {
        // Six albums, four cells: four different albums, one cell each.
        val six = (1..6).map { song("s$it", "Album $it", "Artist $it") }
        val four = chooseCovers(six, 4)
        assertEquals(4, four.size)
        assertEquals(4, four.distinct().size)
        assertEquals(listOf("https://art/s1", "https://art/s2", "https://art/s3", "https://art/s4"), four)

        // Two albums and four cells: one cover from each rather than four from
        // one album. A tile with fewer than four covers draws the lead alone,
        // which is the honest outcome when the queue only has two albums on it.
        val two = (1..4).map { song("a$it", "One Album", "Artist A") } +
            (1..4).map { song("b$it", "Album B", "Artist B") }
        assertEquals(listOf("https://art/a1", "https://art/b1"), chooseCovers(two, 4))
    }

    @Test fun aCollagePrefersDifferentArtistsBeforeDifferentSongs() {
        val songs = listOf(
            song("1", "Album One", "Same Artist"),
            song("2", "Album Two", "Same Artist"),
            song("3", "Album Three", "Other Artist"),
        )
        val covers = chooseCovers(songs, 3)
        // The first two share an artist, so the third is taken before them only
        // if the artist rule outranks the queue order, which it does.
        assertEquals(listOf("https://art/1", "https://art/3", "https://art/2"), covers)
    }

    @Test fun theListenersOwnChartOutranksTheQueueOrder() {
        val songs = listOf(song("late", "A", "X"), song("chart", "B", "Y"))
        val covers = chooseCovers(songs, 1, chartRank = { id -> if (id == "chart") 0 else 99 })
        assertEquals(listOf("https://art/chart"), covers)
    }

    @Test fun aFlatCoverSortsLastButIsStillUsed() {
        CoverPalette.clear()
        CoverPalette.learn("https://art/white", 0xFFFFFFFF.toInt())
        val songs = listOf(song("white", "A", "X"), song("colour", "B", "Y"))
        assertEquals(listOf("https://art/colour"), chooseCovers(songs, 1))
        // With nothing else to draw, the flat one is still better than a hole.
        assertEquals(listOf("https://art/white"), chooseCovers(listOf(song("white", "A", "X")), 1))
        CoverPalette.clear()
    }

    @Test fun twoCollagesNeverShareACellWhileThePoolHasOneSpare() {
        val row = listOf(
            TopPick(TopPickKind.DAILY, images = listOf("https://art/1", "https://art/2", "https://art/3", "https://art/4")),
            TopPick(TopPickKind.FRESH, images = listOf("https://art/1", "https://art/2", "https://art/3", "https://art/4")),
        )
        val pool = (1..12).map { "https://art/$it" }
        val out = TopPicks.fillCovers(row, pool)
        val cells = out.flatMap { it.images }
        assertEquals(8, cells.size)
        assertEquals(8, cells.distinct().size, "cells shared: $cells")
    }

    @Test fun aMoodAvoidsTheArtistAnotherTileIsShowing() {
        val other = TopPick(
            TopPickKind.DAILY,
            images = listOf("https://art/other"),
            preparedSongs = listOf(song("other", "Album O", "Shared Artist")),
        )
        val mood = TopPick(
            TopPickKind.MOOD,
            mood = TopPickMood.CHILL,
            images = listOf("https://art/m1"),
            preparedSongs = listOf(
                song("m1", "Album M1", "Shared Artist"),
                song("m2", "Album M2", "Someone Else"),
            ),
        )
        val out = distinctCovers(listOf(other, mood))
        assertEquals(listOf("https://art/m2"), out[1].images, "the mood took the artist the row already shows")
    }
}
