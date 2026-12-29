package com.music.bitchord.ui.screens

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The Radio grid's last row is centred, not left ragged with an empty cell.
 *
 * The account returns only the mixes it has, so a grid of five tiles in three
 * columns is normal, and the empty sixth cell read as a mix that failed to
 * load. See [gridRowInset].
 */
class MixesGridTest {

    private val tile = 100.dp
    private val spacing = 12.dp

    @Test
    fun aFullRowHasNoInset() {
        assertEquals(0.dp, gridRowInset(columns = 3, rowSize = 3, tile = tile, spacing = spacing))
    }

    @Test
    fun twoTilesInThreeColumnsAreCentredByHalfACell() {
        // One cell missing: half of it at each end, a cell being its tile plus
        // the gap that would have followed it.
        assertEquals(56.dp, gridRowInset(columns = 3, rowSize = 2, tile = tile, spacing = spacing))
    }

    @Test
    fun oneTileInThreeColumnsIsCentredByAWholeCell() {
        assertEquals(112.dp, gridRowInset(columns = 3, rowSize = 1, tile = tile, spacing = spacing))
    }

    @Test
    fun fiveTilesInSixColumnsGetHalfACellAtEachEnd() {
        assertEquals(56.dp, gridRowInset(columns = 6, rowSize = 5, tile = tile, spacing = spacing))
    }

    @Test
    fun aRowWiderThanTheGridGetsNothing() {
        assertEquals(0.dp, gridRowInset(columns = 3, rowSize = 4, tile = tile, spacing = spacing))
    }

    @Test
    fun everyRowOfFiveTilesOnAPhoneIsEitherFullOrCentred() {
        // What the Radio page actually draws: four mixes plus Deep Cuts, three
        // across. First row full, second row of two centred.
        val rows = List(5) { it }.chunked(3)
        assertEquals(listOf(0.dp, 56.dp), rows.map { gridRowInset(3, it.size, tile, spacing) })
    }
}
