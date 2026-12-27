package com.music.bitchord.data.model

/**
 * Taking one row out of a list, and putting it back where it was.
 *
 * This is the shape every optimistic removal in the app needs: the screen shows
 * the row gone immediately, and a refused request restores it at the position
 * the reader last saw it at, not at the end. [Removed] is the receipt.
 */
object ListRowEdit {

    /** [items] without the row at [index], plus the row and where it was. */
    data class Removed<T>(val items: List<T>, val item: T, val index: Int)

    /** The list without the row at [index], or null when that index isn't in [items]. */
    fun <T> removeAt(items: List<T>, index: Int): Removed<T>? {
        if (index !in items.indices) return null
        return Removed(
            items = items.filterIndexed { position, _ -> position != index },
            item = items[index],
            index = index,
        )
    }

    /** The list without the first row [match] accepts, or null when none does. */
    fun <T> removeFirst(items: List<T>, match: (T) -> Boolean): Removed<T>? =
        removeAt(items, items.indexOfFirst(match))

    /**
     * [items] with [removed]'s row back at the position it was taken from.
     *
     * An index past the end of a list that shrank in the meantime goes to the
     * end. A row the caller has already put back is their business: this does
     * not look for duplicates, because it cannot know what "the same row" means
     * for an arbitrary type — [PlaylistRowEdit] is the version that can.
     */
    fun <T> restore(items: List<T>, removed: Removed<T>): List<T> {
        val at = removed.index.coerceIn(0, items.size)
        return items.subList(0, at) + removed.item + items.subList(at, items.size)
    }
}
