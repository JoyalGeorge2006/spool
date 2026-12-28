package com.music.bitchord.data

/**
 * How long a saved Top Picks row may be painted before it is rebuilt.
 *
 * The row is built from listening history, the account's mixes and a handful of
 * artist pages, and it costs a fan-out of requests to produce. What it says
 * changes over a day, not over an hour: a listener's top artists and their
 * newest release are the same at nine in the morning as at noon. Twenty-four
 * hours is long enough that a second open costs nothing and short enough that a
 * release or a new favourite shows up the next day.
 *
 * The row used to be kept for the hour it was built in, so the first open after
 * every hour paid the whole build again. That is the cost this replaces.
 */
object TopPicksFreshness {

    const val TTL_MS: Long = 24L * 60 * 60 * 1000

    /**
     * How long a row that lost a card to a timeout may be painted.
     *
     * A build whose artist page did not answer inside its ceiling produces a
     * row that is missing the cards that artist would have made. That row is
     * still better than a blank shelf, but it must not stand for a day: it is
     * kept just long enough that a second open right after it costs nothing,
     * and the next open after that tries again.
     */
    const val PARTIAL_TTL_MS: Long = 15L * 60 * 1000

    /**
     * Whether a row saved at [savedAt] can still be painted at [now].
     *
     * A row with no timestamp (a file from before timestamps existed) is never
     * fresh: it is rebuilt once and saved with one. A clock that has moved
     * backwards reads as stale rather than as a row that lives forever.
     */
    fun isFresh(
        savedAt: Long,
        now: Long,
        partial: Boolean = false,
        ttlMs: Long = if (partial) PARTIAL_TTL_MS else TTL_MS,
    ): Boolean = savedAt > 0L && now >= savedAt && now - savedAt < ttlMs

    /**
     * How long after an incomplete row was built the next foreground may try
     * again.
     *
     * An incomplete row is retried when the listener comes back to the app,
     * because that is when asking the network again is worth it. The backoff is
     * what stops a launch loop - open, close, open - turning one failure into a
     * fan-out per second.
     */
    const val RETRY_BACKOFF_MS: Long = 60L * 1000

    /**
     * Whether a row saved at [savedAt] should be rebuilt rather than kept.
     *
     * A complete row is rebuilt when its day is over. An incomplete one is
     * rebuilt as soon as the backoff has passed, and never painted for a day.
     */
    fun shouldRebuild(savedAt: Long, now: Long, partial: Boolean): Boolean =
        !isFresh(savedAt, now, partial = partial) ||
            (partial && now - savedAt >= RETRY_BACKOFF_MS)

    /**
     * Whether the saved row belongs to the account in front of us.
     *
     * Two accounts on one phone must never see each other's row, so a mismatch
     * is not a stale row to refresh: it is not this account's row at all.
     */
    fun belongsTo(savedListener: String?, listener: String?): Boolean = savedListener == listener
}
