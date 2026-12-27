package com.music.bitchord.data.model

/**
 * When the Liked Music collection has to be paged into [com.music.bitchord.data.LikeState]
 * again.
 *
 * Opening the Library tab follows Liked Music's continuation chain to the end:
 * one request per hundred liked tracks, every time the tab is opened, for ids
 * this process already holds. Nothing about that collection changes while the
 * listener is reading their own library, so the work is done once and then
 * stands until either the clock or an edit says otherwise.
 *
 * [libraryChanged] is the edit: every like, unlike, save and playlist change
 * goes through it, and so does a pull-to-refresh, so the only staleness left
 * uncovered is a like made on another device.
 */
class LikedIdSync(private val ttlMs: Long) {

    private val window = RefreshWindow(ttlMs)

    /** True when this listener's collection has not been paged within the window. */
    fun shouldSync(identity: String, now: Long = System.currentTimeMillis()): Boolean =
        !window.isFresh(identity, now)

    /** The collection was just paged for [identity]. */
    fun record(identity: String, now: Long = System.currentTimeMillis()) {
        window.record(identity, now)
    }

    /** Something changed the library: the next open pages it again. */
    fun libraryChanged() {
        window.invalidate()
    }
}
