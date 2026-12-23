package com.music.bitchord.ui.replay

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The two players' volumes, and one ramp job each.
 *
 * One job per player is the whole reason this class exists. A crossfade starts
 * the incoming clip's fade-up and the outgoing clip's fade-down in the same
 * call, and a single shared job made the second cancel the first: the incoming
 * clip was left at the first step of its ramp — about three percent — for its
 * whole card, which is a soundtrack that is silent from the second card on.
 *
 * The levels are kept here rather than read back off the players, so a ramp
 * starts from where the last one actually got to, including one that is still
 * running when the next begins.
 */
class ClipVolumes(
    private val scope: CoroutineScope,
    private val stepMs: Int = STEP_MS,
) {

    private val jobs = arrayOfNulls<Job>(2)
    private val levels = floatArrayOf(0f, 0f)

    /** The level [index] is at, or heading to. */
    fun level(index: Int): Float = levels[index]

    /** Puts [index] at [value] with no ramp, cancelling whatever it was doing. */
    fun snap(index: Int, value: Float, set: (Int, Float) -> Unit = { _, _ -> }) {
        jobs[index]?.cancel()
        jobs[index] = null
        levels[index] = value
        set(index, value)
    }

    /**
     * Ramps [index] to [target] over [millis], calling [set] on every step and
     * [onDone] at the end. A zero-length ramp is a snap.
     */
    fun ramp(
        index: Int,
        target: Float,
        millis: Int,
        set: (Int, Float) -> Unit,
        onDone: () -> Unit = {},
    ) {
        jobs[index]?.cancel()
        if (millis <= 0) {
            jobs[index] = null
            levels[index] = target
            set(index, target)
            onDone()
            return
        }
        val from = levels[index]
        jobs[index] = scope.launch {
            val steps = (millis / stepMs).coerceAtLeast(1)
            for (step in 1..steps) {
                val value = from + (target - from) * (step.toFloat() / steps)
                levels[index] = value
                set(index, value)
                delay(stepMs.toLong())
            }
            levels[index] = target
            set(index, target)
            onDone()
        }
    }

    /**
     * Hands [outgoing] to [incoming]: up on one and down on the other over the
     * same window, which is what makes an automatic advance sound like a mix
     * rather than two clips meeting.
     *
     * Both ramps run at once, which is exactly the case a single shared job
     * could not survive.
     */
    fun crossfade(
        incoming: Int,
        outgoing: Int,
        millis: Int,
        set: (Int, Float) -> Unit,
        onOutgoingDone: () -> Unit = {},
    ) {
        ramp(incoming, 1f, millis, set)
        ramp(outgoing, 0f, millis, set, onOutgoingDone)
    }

    /** Stops whatever [index] was doing, leaving it where it is. */
    fun cancel(index: Int) {
        jobs[index]?.cancel()
        jobs[index] = null
    }

    fun cancelAll() {
        jobs.indices.forEach { cancel(it) }
    }

    private companion object {
        /** Twenty-millisecond steps: small enough to be a ramp, large enough not to cost a frame. */
        const val STEP_MS = 20
    }
}
