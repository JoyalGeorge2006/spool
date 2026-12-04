package com.music.bitchord.data

import com.music.bitchord.data.model.LikeStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Ratings changed during this app session, shared by the UI and playback service.
 *
 * The library remains the source for ratings that were already known at load time;
 * these overrides win over it so a notification tap and a player-screen tap paint
 * the same result immediately.
 */
object LikeState {
    private val _overrides = MutableStateFlow<Map<String, LikeStatus>>(emptyMap())
    val overrides: StateFlow<Map<String, LikeStatus>> = _overrides.asStateFlow()

    /**
     * Every track the listener has thumbed down, kept across app restarts.
     * [overrides] only lives for one session, so on its own a dislike stopped
     * counting the next time the app opened. Feeds that must never show a
     * disliked track read this set.
     */
    private val _disliked = MutableStateFlow<Set<String>>(emptySet())
    val disliked: StateFlow<Set<String>> = _disliked.asStateFlow()
    private var saveDisliked: ((Set<String>) -> Unit)? = null

    /** Called once at startup with what the device remembers and how to save it. */
    fun attachDislikedStorage(saved: Set<String>, save: (Set<String>) -> Unit) {
        saveDisliked = save
        _disliked.value = _disliked.value + saved
    }

    fun isDisliked(videoId: String?): Boolean = videoId != null && videoId in _disliked.value

    private fun syncDisliked(videoId: String, status: LikeStatus) {
        val next = if (status == LikeStatus.DISLIKE) _disliked.value + videoId else _disliked.value - videoId
        if (next != _disliked.value) {
            _disliked.value = next
            saveDisliked?.invoke(next)
        }
    }

    fun set(videoId: String, status: LikeStatus) {
        _overrides.value += (videoId to status)
        syncDisliked(videoId, status)
    }

    /**
     * Records a rating read off a track's own menu, but only when the menu
     * actually states one. A missing like button or an absent rating (null)
     * must never overwrite what this session already knows — kept null
     * rather than INDIFFERENT so the two stay distinct — and an explicit
     * override already made this session always wins.
     */
    fun rememberStated(videoId: String, stated: LikeStatus?) {
        if (stated != null && stated != LikeStatus.INDIFFERENT && videoId !in _overrides.value) {
            set(videoId, stated)
        }
    }

    /** Seeds only ratings not already changed explicitly during this session. */
    fun seedLiked(videoIds: Set<String>) {
        if (videoIds.isEmpty()) return
        val next = _overrides.value.toMutableMap()
        videoIds.forEach { next.putIfAbsent(it, LikeStatus.LIKE) }
        if (next != _overrides.value) _overrides.value = next
    }

    fun clear() {
        _overrides.value = emptyMap()
        // Dislikes belong to the signed-in account, so they go with it.
        if (_disliked.value.isNotEmpty()) {
            _disliked.value = emptySet()
            saveDisliked?.invoke(emptySet())
        }
    }
}
