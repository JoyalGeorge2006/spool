package com.music.bitchord.data.model

/**
 * "This was done for this listener, this recently."
 *
 * A key and a lifetime rather than a boolean flag, so both halves of a cache's
 * contract sit in one place: [key] is what the work was done for, which makes a
 * different listener a miss by itself, and [ttlMs] is how long the answer is
 * allowed to stand. [invalidate] is for the caller that knows, before the clock
 * does, that the answer has stopped being true.
 */
class RefreshWindow(private val ttlMs: Long) {

    private var key: String? = null
    private var at: Long = 0L

    /** Whether [key]'s work was done within the last [ttlMs]. A different key is never fresh. */
    fun isFresh(key: String, now: Long = System.currentTimeMillis()): Boolean =
        this.key == key && now - at in 0..ttlMs

    fun record(key: String, now: Long = System.currentTimeMillis()) {
        this.key = key
        this.at = now
    }

    fun invalidate() {
        key = null
        at = 0L
    }
}
