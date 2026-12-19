package com.music.bitchord.ui.screens

/**
 * Where the app hangs its scroll measurement.
 *
 * The page knows when the listener starts and stops scrolling; the frame timing
 * lives in the app, because it needs the window. This is the one wire between
 * them, and it does nothing at all until the app sets it.
 */
object ScrollWatch {
    var onStart: ((String) -> Unit)? = null
    var onStop: ((String) -> Unit)? = null

    fun start(label: String) {
        onStart?.invoke(label)
    }

    fun stop(label: String) {
        onStop?.invoke(label)
    }
}
