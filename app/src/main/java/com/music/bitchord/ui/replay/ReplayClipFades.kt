package com.music.bitchord.ui.replay

/**
 * The timing of the Replay soundtrack: every fade, every boundary, in one
 * place.
 *
 * Kept out of the player because these are the numbers the spec names, and a
 * number buried in a coroutine is a number nobody can check without listening
 * to the phone. Here they are values with a test.
 */
object ReplayClipFades {

    /** A clip arriving on a card that was not already playing one. */
    const val FADE_IN_MS = 300

    /** One clip handing over to the next as the story advances on its own. */
    const val CROSSFADE_MS = 700

    /** A forward tap, which is meant to read as a page turn rather than a mix. */
    const val FORWARD_MS = 150

    /** A back tap. Quicker than forward: it is an undo, not a transition. */
    const val BACK_MS = 120

    /** The main player coming back after the story closes. */
    const val RESTORE_MS = 400

    /** The speaker button's ramp. A hard stop clicks. */
    const val MUTE_MS = 200

    /**
     * How long before a card ends its successor starts being prepared.
     *
     * Two seconds is the spec's number and it is about the network, not the
     * ear: a stream that has not been resolved by then will not be ready in
     * time, and a card whose successor is not ready goes silent rather than
     * holding the story.
     */
    const val PRELOAD_LEAD_MS = 2_000

    /** The fade to use when the story moves from one card to another. */
    fun forAdvance(manual: Boolean, forward: Boolean): Int = when {
        !manual -> CROSSFADE_MS
        forward -> FORWARD_MS
        else -> BACK_MS
    }

    /** When to begin preparing the next clip, given this card's length. */
    fun preloadAtMs(cardMillis: Long): Long = (cardMillis - PRELOAD_LEAD_MS).coerceAtLeast(0L)
}
