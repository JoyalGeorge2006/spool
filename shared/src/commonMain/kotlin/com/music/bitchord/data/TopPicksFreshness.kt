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
     * Whether a row saved at [savedAt] can still be painted at [now].
     *
     * A row with no timestamp (a file from before timestamps existed) is never
     * fresh: it is rebuilt once and saved with one. A clock that has moved
     * backwards reads as stale rather than as a row that lives forever.
     */
    fun isFresh(savedAt: Long, now: Long, ttlMs: Long = TTL_MS): Boolean =
        savedAt > 0L && now >= savedAt && now - savedAt < ttlMs

    /**
     * Whether the saved row belongs to the account in front of us.
     *
     * Two accounts on one phone must never see each other's row, so a mismatch
     * is not a stale row to refresh: it is not this account's row at all.
     */
    fun belongsTo(savedListener: String?, listener: String?): Boolean = savedListener == listener
}
