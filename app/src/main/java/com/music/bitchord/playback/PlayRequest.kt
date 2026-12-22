package com.music.bitchord.playback

import java.util.concurrent.atomic.AtomicLong

/**
 * Which user play request is the current one.
 *
 * A tap starts work that finishes later: a bounded context registers, a window
 * materialises, a continuation page arrives, a canonical item list is built off
 * the main thread, a top-up decides what to append. Any of those can land after
 * the listener has asked for something else, and when one does it rewrites the
 * player around the track they already left — the queue jumps back, the player
 * pauses on the previous song, and nothing in the UI explains it.
 *
 * This is the counter that lets a writer say which request it started under,
 * and drop its own write when that is no longer the request the listener last
 * made. [begin] is called from the one place every user intent passes through,
 * so there is a single line to trust rather than a bump per call site.
 */
class PlayRequest {
    private val generation = AtomicLong(0L)

    /** A new user request. Everything started before this one is stale. */
    fun begin(): Long = generation.incrementAndGet()

    /** The request to capture when starting work that will finish later. */
    fun current(): Long = generation.get()

    /** True while [token] is still the request the listener last made. */
    fun isCurrent(token: Long): Boolean = generation.get() == token
}
