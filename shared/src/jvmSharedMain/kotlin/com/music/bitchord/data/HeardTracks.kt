package com.music.bitchord.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Every track this device has played far enough to count as heard, kept
 * across restarts. Fresh excludes all of them, so it never plays a song the
 * listener has already played in Spool, whatever YouTube's own history says.
 */
object HeardTracks {
    private const val MAX_IDS = 20_000
    private val _ids = MutableStateFlow<Set<String>>(emptySet())
    val ids: StateFlow<Set<String>> = _ids.asStateFlow()
    private var save: ((Set<String>) -> Unit)? = null

    fun attachStorage(saved: Set<String>, save: (Set<String>) -> Unit) {
        this.save = save
        _ids.value = _ids.value + saved
    }

    fun add(videoId: String) {
        if (videoId.isBlank() || videoId in _ids.value) return
        var next = _ids.value + videoId
        if (next.size > MAX_IDS) next = next.drop(next.size - MAX_IDS).toSet()
        _ids.value = next
        save?.invoke(next)
    }

    fun clear() {
        _ids.value = emptySet()
        save?.invoke(emptySet())
    }
}

/**
 * The Speed dial tiles the listener has pinned, by key: a dial's kind name, or
 * "MOOD:<name>" for a mood. Pinned moods keep their tile; the others follow
 * the hour.
 */
object DialPins {
    private val _keys = MutableStateFlow<Set<String>>(emptySet())
    val keys: StateFlow<Set<String>> = _keys.asStateFlow()
    private var save: ((Set<String>) -> Unit)? = null

    fun attachStorage(saved: Set<String>, save: (Set<String>) -> Unit) {
        this.save = save
        _keys.value = _keys.value + saved
    }

    fun toggle(key: String) {
        val next = if (key in _keys.value) _keys.value - key else _keys.value + key
        _keys.value = next
        save?.invoke(next)
    }
}
