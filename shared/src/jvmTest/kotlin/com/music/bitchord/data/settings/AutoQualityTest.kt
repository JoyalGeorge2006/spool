package com.music.bitchord.data.settings

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Auto quality's policy, driven directly: no player, no buffer, no clock.
 */
class AutoQualityTest {

    @Test
    fun `auto is off on a connection it was not turned on for`() {
        assertNull(autoQualityCeiling(true, false, AudioQuality.LOSSLESS, AudioQuality.MEDIUM, metered = true))
        assertNull(autoQualityCeiling(false, true, AudioQuality.LOSSLESS, AudioQuality.MEDIUM, metered = false))
        assertNull(autoQualityCeiling(false, false, AudioQuality.LOSSLESS, AudioQuality.MEDIUM, metered = null))
    }

    @Test
    fun `each connection uses its own ceiling`() {
        assertEquals(
            AudioQuality.LOSSLESS,
            autoQualityCeiling(true, true, AudioQuality.LOSSLESS, AudioQuality.MEDIUM, metered = false),
        )
        assertEquals(
            AudioQuality.MEDIUM,
            autoQualityCeiling(true, true, AudioQuality.LOSSLESS, AudioQuality.MEDIUM, metered = true),
        )
        // An adjusted ceiling is what Auto uses, not the default.
        assertEquals(
            AudioQuality.HIGH,
            autoQualityCeiling(true, true, AudioQuality.HIGH, AudioQuality.MEDIUM, metered = false),
        )
    }

    @Test
    fun `a short buffer steps one rung below the ceiling`() {
        val cap = nextAutoQualityCap(null, AudioQuality.LOSSLESS, bufferLow = true, newTrack = false)
        assertEquals(AudioQuality.HIGH, cap)
    }

    @Test
    fun `a buffer that stays short keeps stepping, and stops at the floor`() {
        var cap: AudioQuality? = null
        cap = nextAutoQualityCap(cap, AudioQuality.LOSSLESS, bufferLow = true, newTrack = false)
        assertEquals(AudioQuality.HIGH, cap)
        cap = nextAutoQualityCap(cap, AudioQuality.LOSSLESS, bufferLow = true, newTrack = false)
        assertEquals(AudioQuality.MEDIUM, cap)
        cap = nextAutoQualityCap(cap, AudioQuality.LOSSLESS, bufferLow = true, newTrack = false)
        assertEquals(AudioQuality.LOW, cap)
        // LOW is the floor: another short sample does not walk off the end.
        cap = nextAutoQualityCap(cap, AudioQuality.LOSSLESS, bufferLow = true, newTrack = false)
        assertEquals(AudioQuality.LOW, cap)
    }

    @Test
    fun `a ceiling already at the floor has nothing to step down to`() {
        val cap = nextAutoQualityCap(null, AudioQuality.LOW, bufferLow = true, newTrack = false)
        assertEquals(AudioQuality.LOW, cap)
        assertEquals(AudioQuality.LOW, nextAutoQualityCap(cap, AudioQuality.LOW, bufferLow = true, newTrack = false))
    }

    @Test
    fun `a buffer that recovers mid-song keeps the cap it stepped to`() {
        val stepped = nextAutoQualityCap(null, AudioQuality.LOSSLESS, bufferLow = true, newTrack = false)
        assertEquals(AudioQuality.HIGH, stepped)
        val recovered = nextAutoQualityCap(stepped, AudioQuality.LOSSLESS, bufferLow = false, newTrack = false)
        assertEquals(AudioQuality.HIGH, recovered)
    }

    @Test
    fun `a later song lifts the cap back to the ceiling`() {
        val stepped = nextAutoQualityCap(null, AudioQuality.LOSSLESS, bufferLow = true, newTrack = false)
        assertNull(nextAutoQualityCap(stepped, AudioQuality.LOSSLESS, bufferLow = false, newTrack = true))
    }

    @Test
    fun `a later song on a still-short buffer steps down instead of lifting`() {
        val stepped = nextAutoQualityCap(null, AudioQuality.LOSSLESS, bufferLow = true, newTrack = false)
        assertEquals(
            AudioQuality.MEDIUM,
            nextAutoQualityCap(stepped, AudioQuality.LOSSLESS, bufferLow = true, newTrack = true),
        )
    }

    @Test
    fun `turning auto off clears the cap`() {
        val stepped = nextAutoQualityCap(null, AudioQuality.LOSSLESS, bufferLow = true, newTrack = false)
        assertNull(nextAutoQualityCap(stepped, ceiling = null, bufferLow = true, newTrack = false))
        assertNull(nextAutoQualityCap(stepped, ceiling = null, bufferLow = false, newTrack = true))
    }

    @Test
    fun `a cap left over from a higher ceiling never outranks the lowered one`() {
        // Auto stepped to HIGH under Lossless; the listener then lowered the
        // ceiling to Medium. The stale cap is kept as-is by the policy, and the
        // ceiling's own minimum is what decides what plays (see ceilingFor).
        val cap = nextAutoQualityCap(AudioQuality.HIGH, AudioQuality.MEDIUM, bufferLow = false, newTrack = false)
        assertEquals(AudioQuality.HIGH, cap)
        // A step from there lands on the floor, because the ceiling it is judged
        // against is Medium, not the stale HIGH.
        assertEquals(
            AudioQuality.LOW,
            nextAutoQualityCap(cap, AudioQuality.MEDIUM, bufferLow = true, newTrack = false),
        )
    }

    @Test
    fun `auto caps a healthy stream at its own ceiling, not the manual rung`() {
        // At rest the step-down is null, which means "at the ceiling" — the cap
        // the picker has to apply is still the ceiling itself.
        assertEquals(AudioQuality.MEDIUM, autoQualityLimit(AudioQuality.MEDIUM, null))
        // A step below the ceiling is the cap.
        assertEquals(AudioQuality.LOW, autoQualityLimit(AudioQuality.MEDIUM, AudioQuality.LOW))
        // A step left over from a higher ceiling never raises a lowered one.
        assertEquals(AudioQuality.MEDIUM, autoQualityLimit(AudioQuality.MEDIUM, AudioQuality.HIGH))
        // Auto off on this connection: no cap at all.
        assertNull(autoQualityLimit(null, null))
        assertNull(autoQualityLimit(null, AudioQuality.LOW))
    }
}
