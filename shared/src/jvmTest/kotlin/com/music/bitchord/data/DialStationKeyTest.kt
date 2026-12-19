package com.music.bitchord.data

import com.music.bitchord.data.model.*
import kotlin.test.*

/**
 * Three tiles on the dial showed one cover: Party, Focus and Chill, the three
 * tiles with no art of their own. Every one of those tiles is a mood station,
 * and the prepared-covers cache identifies a station by kind plus playlist or
 * title. A mood station carries neither a playlist nor a title, so every mood
 * on the dial shares one cache entry: one queue, one cover, three tiles.
 */
class DialStationKeyTest {
    private fun mood(m: TopPickMood) = TopPick(TopPickKind.MOOD, mood = m)

    @Test fun everyMoodStationHasItsOwnCacheKey() {
        val keys = listOf(TopPickMood.PARTY, TopPickMood.FOCUS, TopPickMood.CHILL).map { TopPicks.stationKey(mood(it)) }
        assertEquals(3, keys.distinct().size, "the three moods share one prepared-station entry: $keys")
    }

    @Test fun theHourMoodDoesNotShareTheCacheEntryEither() {
        val hourly = TopPicks.stationKey(mood(TopPickMood.EVENING))
        val plain = TopPicks.stationKey(mood(TopPickMood.PARTY))
        assertNotEquals(hourly, plain)
    }

    @Test fun theFixedDialsStayApart() {
        val daily = TopPick(TopPickKind.DAILY, watch = WatchTarget("playlist-one", "seed"))
        val random = TopPick(TopPickKind.RANDOM_DAILY, watch = WatchTarget("playlist-one", "seed"))
        assertNotEquals(TopPicks.stationKey(daily), TopPicks.stationKey(random))
    }
}
