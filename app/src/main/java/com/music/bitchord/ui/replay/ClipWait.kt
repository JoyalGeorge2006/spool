package com.music.bitchord.ui.replay

/**
 * The clip a card is waiting on a stream for.
 *
 * The card the story opens on has no resolved stream — resolving one is a
 * network round trip — and the player used to give up there: the clip never
 * started and nothing asked again, so the number one song's card was silent for
 * its whole eighteen seconds. The player now records what it is waiting for
 * here, and a resolution that lands for that clip starts it.
 *
 * Kept apart from the player so the rule can be read and tested without an
 * ExoPlayer: one clip waits at a time, a card change replaces it, and a
 * resolution for a clip that is no longer on screen starts nothing.
 */
class ClipWait {

    private var waiting: ReplayClip? = null

    /** The clip on screen that has no stream yet. */
    fun expect(clip: ReplayClip) {
        waiting = clip
    }

    /** Nothing is waiting: the card started, closed, or was muted. */
    fun clear() {
        waiting = null
    }

    fun isWaitingFor(videoId: String): Boolean = waiting?.song?.videoId == videoId

    /**
     * The waiting clip if [videoId] is the stream it needs, taken so that it
     * starts once and only once.
     */
    fun takeIfResolved(videoId: String): ReplayClip? {
        val clip = waiting ?: return null
        if (clip.song.videoId != videoId) return null
        waiting = null
        return clip
    }
}
