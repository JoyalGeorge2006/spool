package com.music.bitchord

import com.music.bitchord.ui.replay.ClipVolumes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The soundtrack's two volume ramps.
 *
 * These drive the same calls the player makes, in the same order, and assert the
 * numbers a listener would hear: a crossfade brings the incoming clip up while
 * it takes the outgoing one down. The defect they were written for was a single
 * shared ramp job — the second ramp cancelled the first, the incoming clip
 * stayed at the first step of its fade, and the soundtrack was silent from the
 * second card on. A test of the fade constants could not see it; this one does,
 * because it reads the volume the incoming clip actually reached.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ReplayClipVolumesTest {
    // The ramps run on the test's own scope, not backgroundScope: advanceUntilIdle
    // does not drive work launched on the background one, so every ramp here
    // stopped at the step advanceTimeBy happened to reach and the numbers read
    // low. Nothing about the ramps changes — same calls, same order.

    @Test
    fun `a crossfade raises the incoming clip while the outgoing one falls`() = runTest {
        val volumes = ClipVolumes(this, stepMs = 10)
        val heard = FloatArray(2)
        val set: (Int, Float) -> Unit = { index, value -> heard[index] = value }
        volumes.snap(0, 1f, set)
        volumes.snap(1, 0f, set)

        volumes.crossfade(incoming = 1, outgoing = 0, millis = 200, set = set) { heard[0] = 0f }

        advanceTimeBy(101)
        runCurrent()
        assertTrue(
            "the incoming clip never came up: it was at ${heard[1]} halfway through the fade",
            heard[1] > 0.3f,
        )
        assertTrue(
            "the outgoing clip had not started going down: it was at ${heard[0]}",
            heard[0] < 0.95f,
        )

        advanceUntilIdle()
        assertEquals(1f, heard[1], 0.001f)
        assertEquals(0f, heard[0], 0.001f)
    }

    @Test
    fun `starting the second ramp does not cancel the first`() = runTest {
        // The player starts these two in this order, one line apart.
        val volumes = ClipVolumes(this, stepMs = 10)
        val heard = FloatArray(2)
        val set: (Int, Float) -> Unit = { index, value -> heard[index] = value }

        volumes.ramp(1, 1f, 200, set)
        volumes.ramp(0, 0f, 200, set)

        advanceUntilIdle()
        assertEquals("the incoming clip was left at ${heard[1]}", 1f, heard[1], 0.001f)
        assertEquals(0f, heard[0], 0.001f)
    }

    @Test
    fun `a new ramp on the same player replaces the old one`() = runTest {
        val volumes = ClipVolumes(this, stepMs = 10)
        val heard = FloatArray(2)
        val set: (Int, Float) -> Unit = { index, value -> heard[index] = value }

        volumes.ramp(0, 1f, 200, set)
        advanceTimeBy(101)
        runCurrent()
        volumes.ramp(0, 0f, 200, set)

        advanceUntilIdle()
        assertEquals(0f, heard[0], 0.001f)
        assertEquals(0f, volumes.level(0), 0.001f)
    }

    @Test
    fun `a snap stops the ramp it interrupts`() = runTest {
        val volumes = ClipVolumes(this, stepMs = 10)
        val heard = FloatArray(2)
        val set: (Int, Float) -> Unit = { index, value -> heard[index] = value }

        volumes.ramp(1, 1f, 200, set)
        advanceTimeBy(51)
        runCurrent()
        volumes.snap(1, 0f, set)

        advanceUntilIdle()
        assertEquals(0f, heard[1], 0.001f)
        assertEquals(0f, volumes.level(1), 0.001f)
    }

    @Test
    fun `a zero length ramp is a snap and still reports done`() = runTest {
        val volumes = ClipVolumes(this, stepMs = 10)
        var done = false
        volumes.ramp(0, 1f, 0, set = { _, _ -> }) { done = true }
        assertTrue("a zero-length ramp never finished", done)
        assertEquals(1f, volumes.level(0), 0.001f)
    }
}
