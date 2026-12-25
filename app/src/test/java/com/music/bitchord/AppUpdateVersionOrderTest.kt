package com.music.bitchord

import com.music.bitchord.data.AppUpdateChecker
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Which release the updater counts as newer than the one installed.
 *
 * The comparison is the whole feature: a channel that resolves to a build it
 * will not offer is indistinguishable, from the phone, from a channel with
 * nothing to offer. These are the cases that decide it, written before the fix
 * because the old rule got the beta ones wrong in a way that looked like
 * "up to date".
 *
 * The rule a reader would use: compare the numbers, then let a clean release beat
 * any beta of the same numbers, then compare the beta number itself so 7.16
 * outranks 7.15 and 7.10 outranks 7.9.
 */
class AppUpdateVersionOrderTest {
    private fun newer(latest: String, current: String) = AppUpdateChecker.isNewer(latest, current)

    @Test
    fun aLaterBetaIsOfferedToAnEarlierOne() {
        assertTrue("beta7.16 must be offered to a phone on beta7.15", newer("2.1.17-beta7.16", "2.1.17-beta7.15"))
    }

    @Test
    fun anEarlierBetaIsNeverOfferedToALaterOne() {
        assertFalse(newer("2.1.17-beta7.15", "2.1.17-beta7.16"))
    }

    @Test
    fun aCleanReleaseOutranksAnyBetaOfTheSameNumbers() {
        assertTrue(newer("2.1.17", "2.1.17-beta7.17"))
        assertFalse(newer("2.1.17-beta7.17", "2.1.17"))
    }

    @Test
    fun aBetaNeverOffersItself() {
        assertFalse(newer("2.1.17-beta7.16", "2.1.17-beta7.16"))
        assertFalse(newer("2.1.17", "2.1.17"))
    }

    @Test
    fun betaNumbersCompareAsNumbersRatherThanText() {
        assertTrue(newer("2.1.17-beta7.10", "2.1.17-beta7.9"))
        assertFalse(newer("2.1.17-beta7.9", "2.1.17-beta7.10"))
        assertTrue(newer("2.1.17-beta7.15", "2.1.17-beta7.1"))
        assertTrue(newer("2.1.17-beta7.1", "2.1.17-beta7"))
    }

    @Test
    fun theBaseNumberStillOutranksTheBetaNumber() {
        assertTrue(newer("2.1.18-beta1", "2.1.17-beta7.16"))
        assertFalse(newer("2.1.17-beta9", "2.1.18-beta1"))
    }

    @Test
    fun cleanNumbersKeepTheirOldOrder() {
        assertTrue(newer("2.1.18", "2.1.17"))
        assertFalse(newer("2.1.17", "2.1.18"))
        assertTrue(newer("1.10", "1.9"))
        assertFalse(newer("1.9", "1.10"))
    }
}
