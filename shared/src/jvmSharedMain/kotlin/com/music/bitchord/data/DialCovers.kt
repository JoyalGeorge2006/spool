package com.music.bitchord.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The dial's cover rotation, kept across restarts.
 *
 * Two things make a refresh look like a refresh rather than a redraw. The
 * offset moves every build, so the covers a tile borrows are a different slice
 * of the pool each time instead of the same one; and the covers that have
 * actually been drawn are remembered, so a build where the catalogue answers
 * slowly, or not at all, still has real artwork to lend rather than falling
 * back to a flat icon.
 *
 * It is per listener because the offset and the covers belong to what this
 * device has been shown, not to the app.
 */
object DialCovers {
    /** How many drawn covers are remembered. Three dials' worth of tiles. */
    const val MAX_RECENT = 24

    private val _rotation = MutableStateFlow(0)
    private val _recent = MutableStateFlow<List<String>>(emptyList())

    private var saveRotation: ((Int) -> Unit)? = null
    private var saveRecent: ((List<String>) -> Unit)? = null

    /** The offset the next build starts from. */
    val rotation: Int get() = _rotation.value

    /** Covers this device has drawn, most recently drawn first. */
    val recent: StateFlow<List<String>> = _recent.asStateFlow()

    fun attachStorage(
        rotation: Int,
        recent: List<String>,
        saveRotation: (Int) -> Unit,
        saveRecent: (List<String>) -> Unit,
    ) {
        this.saveRotation = saveRotation
        this.saveRecent = saveRecent
        _rotation.value = rotation
        _recent.value = recent.mapNotNull { it.takeIf(String::isNotBlank) }.distinct().take(MAX_RECENT)
    }

    /**
     * Advances the rotation and returns the offset this build should use.
     *
     * Wraps at a small number rather than growing forever: the offset only ever
     * indexes a pool, and a value that keeps climbing would be persisted as a
     * number that means nothing after a few thousand refreshes.
     */
    fun nextOffset(): Int {
        val next = (_rotation.value + 1) % ROTATION_WRAP
        _rotation.value = next
        saveRotation?.invoke(next)
        return next
    }

    /** Records covers that were actually drawn, newest first, bounded. */
    fun remember(urls: List<String>) {
        val fresh = urls.mapNotNull { it.takeIf { url -> url.startsWith("http") } }.distinct()
        if (fresh.isEmpty()) return
        val merged = (fresh + _recent.value).distinct().take(MAX_RECENT)
        if (merged == _recent.value) return
        _recent.value = merged
        saveRecent?.invoke(merged)
    }

    /** For tests and for a signed-out reset. */
    fun clear() {
        _rotation.value = 0
        _recent.value = emptyList()
        saveRotation?.invoke(0)
        saveRecent?.invoke(emptyList())
    }

    private const val ROTATION_WRAP = 97
}
