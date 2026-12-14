package com.music.bitchord.ui.player

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * A track the player could not play at all, and the retry the listener can ask
 * for without the queue moving.
 *
 * Approved shape (drawn mockup, 14 Dec): the player's existing meta line says
 * "Can't play this track" and Retry is part of that same line. Nothing is
 * added to the screen and no control is drawn.
 *
 * The player owns the state; this is only how it reaches the UI and how the
 * tap reaches back. [retries] ticks once per tap, which the service collects.
 */
object PlaybackUnavailable {
    private val _state = MutableStateFlow(UnavailableTrackUi())
    val state: StateFlow<UnavailableTrackUi> = _state.asStateFlow()

    private val _retries = MutableStateFlow(0)

    /** Ticks once per tap of Retry; the player does the retrying. */
    val retries: StateFlow<Int> = _retries.asStateFlow()

    fun mark(title: String) {
        _state.value = UnavailableTrackUi(title = title)
    }

    fun clear() {
        if (_state.value.title.isNotEmpty() || _state.value.retrying) {
            _state.value = UnavailableTrackUi()
        }
    }

    fun requestRetry() {
        val current = _state.value
        if (current.title.isEmpty() || current.retrying) return
        _state.value = current.copy(retrying = true)
        _retries.value += 1
    }
}

/** What the meta line says about a track that cannot be played. */
data class UnavailableTrackUi(
    val title: String = "",
    /** A retry has been asked for and the player has not answered yet. */
    val retrying: Boolean = false,
) {
    val active: Boolean get() = title.isNotEmpty()
}
