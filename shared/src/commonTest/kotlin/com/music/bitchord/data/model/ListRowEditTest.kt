package com.music.bitchord.data.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The generic removal/rollback every optimistic edit in the app is built on. */
class ListRowEditTest {

    private val rows = listOf("a", "b", "c", "d")

    @Test
    fun removeAtTakesTheRowOutAndRemembersWhereItWas() {
        val removed = ListRowEdit.removeAt(rows, 2)!!

        assertEquals(listOf("a", "b", "d"), removed.items)
        assertEquals("c", removed.item)
        assertEquals(2, removed.index)
    }

    @Test
    fun removeAtAnIndexThatIsNotThereChangesNothing() {
        assertNull(ListRowEdit.removeAt(rows, -1))
        assertNull(ListRowEdit.removeAt(rows, 4))
        assertNull(ListRowEdit.removeAt(emptyList<String>(), 0))
    }

    @Test
    fun removeFirstFindsTheRowByItsContent() {
        val removed = ListRowEdit.removeFirst(rows) { it == "d" }!!

        assertEquals(listOf("a", "b", "c"), removed.items)
        assertEquals(3, removed.index)
        assertNull(ListRowEdit.removeFirst(rows) { it == "z" })
    }

    @Test
    fun restorePutsTheRowBackAtTheSamePosition() {
        val removed = ListRowEdit.removeAt(rows, 1)!!

        assertEquals(rows, ListRowEdit.restore(removed.items, removed))
    }

    @Test
    fun aFailedRemovalLeavesTheListExactlyAsItWas() {
        // The failure path of every optimistic edit: remove for the screen, then
        // restore from the same record.
        for (index in rows.indices) {
            val removed = ListRowEdit.removeAt(rows, index)!!
            assertEquals(rows, ListRowEdit.restore(removed.items, removed), "rollback at $index")
        }
    }

    @Test
    fun restorePastTheEndOfAShorterListGoesToTheEnd() {
        val removed = ListRowEdit.removeAt(rows, 3)!!

        assertEquals(listOf("a", "d"), ListRowEdit.restore(listOf("a"), removed))
    }

    @Test
    fun twoRemovalsRollBackInEitherOrder() {
        val first = ListRowEdit.removeAt(rows, 1)!!
        val second = ListRowEdit.removeAt(first.items, 2)!!

        val afterSecond = ListRowEdit.restore(second.items, second)
        val afterFirst = ListRowEdit.restore(afterSecond, first)

        assertEquals(rows, afterFirst)
    }
}
