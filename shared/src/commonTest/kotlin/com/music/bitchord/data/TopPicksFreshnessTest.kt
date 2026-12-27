package com.music.bitchord.data

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * When a saved Top Picks row may be painted instead of rebuilt. See
 * [TopPicksFreshness].
 */
class TopPicksFreshnessTest {

    private val hour = 60L * 60 * 1000
    private val now = 1_700_000_000_000L

    @Test
    fun aRowSavedAnHourAgoIsFresh() {
        assertTrue(TopPicksFreshness.isFresh(savedAt = now - hour, now = now))
    }

    @Test
    fun aRowSavedJustInsideADayIsFresh() {
        assertTrue(TopPicksFreshness.isFresh(savedAt = now - TopPicksFreshness.TTL_MS + 1, now = now))
    }

    @Test
    fun aRowSavedADayAgoIsNotFresh() {
        assertFalse(TopPicksFreshness.isFresh(savedAt = now - TopPicksFreshness.TTL_MS, now = now))
    }

    @Test
    fun aRowWithNoTimestampIsNotFresh() {
        assertFalse(TopPicksFreshness.isFresh(savedAt = 0L, now = now))
    }

    @Test
    fun aClockThatMovedBackwardsDoesNotMakeARowLiveForever() {
        assertFalse(TopPicksFreshness.isFresh(savedAt = now + hour, now = now))
    }

    @Test
    fun theDefaultLifetimeIsADay() {
        assertTrue(TopPicksFreshness.TTL_MS == 24L * hour)
    }

    @Test
    fun anotherAccountsRowIsNotOurs() {
        assertFalse(TopPicksFreshness.belongsTo("account-a", "account-b"))
        assertTrue(TopPicksFreshness.belongsTo("account-a", "account-a"))
        assertTrue(TopPicksFreshness.belongsTo(null, null))
    }
}
