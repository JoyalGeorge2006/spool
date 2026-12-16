package com.music.bitchord

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.stats.ListeningStats
import com.music.bitchord.ui.components.LIVE_MINUTES_MS
import com.music.bitchord.ui.components.liveMinutes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.YearMonth

/**
 * The Library's month map draws today's cell, and it has to keep drawing it
 * while the music plays. These two tests are the two halves of that: the
 * cadence it redraws at, and the fact that a sample which has not been written
 * to disk yet still reaches the map.
 */
@RunWith(RobolectricTestRunner::class)
class LibraryLiveRefreshTest {

    @Test
    fun `a burst of samples costs one read a minute`() = runTest {
        val samples = MutableStateFlow(0L)
        var reads = 0
        val job = launch { samples.liveMinutes().collect { reads++ } }
        runCurrent()

        // The counter as it stands is not news: the map has just read the month.
        assertEquals("nothing is read before the first sample", 0, reads)

        samples.value = 1
        advanceTimeBy(LIVE_MINUTES_MS - 1)
        runCurrent()
        assertEquals("nothing is read before the minute is up", 0, reads)

        // Three samples inside the wait collapse into the one read.
        samples.value = 2
        samples.value = 3
        advanceTimeBy(2)
        runCurrent()
        assertEquals("one read once the minute is up", 1, reads)

        advanceTimeBy(LIVE_MINUTES_MS - 1)
        runCurrent()
        assertEquals("the burst did not queue extra reads", 1, reads)

        job.cancel()
    }

    @Test
    fun `a sample that has not been written yet still reaches the month`() = runTest {
        ListeningStats.init(ApplicationProvider.getApplicationContext<Context>())
        val before = ListeningStats.revision.value
        val month = YearMonth.now()
        val day = LocalDate.now().dayOfMonth

        ListeningStats.record(
            Song(videoId = "live-refresh-test", title = "Test", artist = "Test", thumbnailUrl = null),
            playedMs = 120_000L,
            countsAsPlay = false,
        )

        assertTrue("recording bumps the counter the map watches", ListeningStats.revision.value > before)
        val days = ListeningStats.daysWritten(month)
        assertEquals("the open month is written before it is read", 120_000L, days[day] ?: 0L)
    }
}
