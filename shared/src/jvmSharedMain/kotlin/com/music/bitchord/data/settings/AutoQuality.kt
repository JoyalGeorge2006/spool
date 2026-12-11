package com.music.bitchord.data.settings

/**
 * Auto quality: the policy, with no Android and no player in it.
 *
 * Auto is a ceiling per connection (the listener's own choice of how good it may
 * get) plus a temporary cap that steps below it while the buffer is short. The
 * cap only ever comes back up on a later song, never mid-song, because the one
 * thing a step-up must not do is swap the recording under a listener who is
 * already hearing it. Everything here is a pure function of the values it is
 * given, so the behaviour is testable without a device.
 */

/** How often Auto looks at the buffer. */
const val AUTO_QUALITY_SAMPLE_MS: Long = 5_000L

/** Buffered audio below this, while playing, is a short buffer. */
const val AUTO_QUALITY_LOW_BUFFER_MS: Long = 8_000L

/** Consecutive short samples before Auto steps down a rung, so one dip is not a step. */
const val AUTO_QUALITY_LOW_SAMPLES: Int = 2

/** The rung below this one, or null when this is already the floor. */
fun AudioQuality.stepDown(): AudioQuality? =
    AudioQuality.entries.firstOrNull { it.ordinal == ordinal - 1 }

/**
 * The ceiling Auto may use on the connection in hand, or null when Auto is off
 * there. Off is the default on both screens: nothing here changes what plays
 * until the listener turns it on.
 */
fun autoQualityCeiling(
    autoWifi: Boolean,
    autoCellular: Boolean,
    ceilingWifi: AudioQuality,
    ceilingCellular: AudioQuality,
    metered: Boolean?,
): AudioQuality? =
    if (metered == true) {
        if (autoCellular) ceilingCellular else null
    } else {
        if (autoWifi) ceilingWifi else null
    }

/**
 * The cap Auto should be applying after one look at the buffer.
 *
 * - A short buffer steps one rung below what is playing now, and stops at the
 *   floor rather than falling off it.
 * - A later song lifts the cap back to the ceiling. That is the only place
 *   quality comes back up.
 * - Anything else leaves the cap where it is, so a buffer that recovers mid-song
 *   does not start swapping streams.
 * - With no ceiling (Auto off on this connection) there is no cap at all.
 */
/**
 * The cap Auto puts on a stream started right now: its ceiling for this
 * connection, lowered by the step it took while the buffer was short. Null when
 * Auto is off here.
 *
 * This is what the quality picker has to see. A null [nextAutoQualityCap] means
 * "Auto is at its ceiling", which is a cap, not the absence of one — treating it
 * as absence is how Auto ends up fetching the manual setting instead of its own
 * ceiling on a healthy connection.
 */
fun autoQualityLimit(ceiling: AudioQuality?, cap: AudioQuality?): AudioQuality? {
    if (ceiling == null) return null
    return if (cap != null && cap.ordinal < ceiling.ordinal) cap else ceiling
}

fun nextAutoQualityCap(
    cap: AudioQuality?,
    ceiling: AudioQuality?,
    bufferLow: Boolean,
    newTrack: Boolean,
): AudioQuality? {
    if (ceiling == null) return null
    val playing = cap?.let { if (it.ordinal < ceiling.ordinal) it else ceiling } ?: ceiling
    return when {
        bufferLow -> playing.stepDown() ?: playing
        newTrack -> null
        else -> cap
    }
}
