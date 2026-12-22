package com.music.bitchord.ui.stats

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.music.bitchord.data.stats.ArtistFacts
import com.music.bitchord.data.stats.ListeningStats
import com.music.bitchord.data.stats.ReplaySummary
import com.music.bitchord.data.stats.StatsRange
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop

/**
 * The Stats page's state: which window is open, and the numbers for it.
 *
 * Held here rather than in the app's view model for the same reason the Replay's
 * is (see [com.music.bitchord.ui.replay.rememberReplayState]): it is only alive
 * while the page is, the summary is a merge of a few files, and keeping every
 * chart in a model that outlives the screen would hold artwork URLs for the rest
 * of the session. The *range* survives, because it is a choice rather than a
 * result.
 */
class StatsState(
    val range: StatsRange,
    val summary: ReplaySummary?,
    val loading: Boolean,
)

/**
 * @param active whether the Stats page is on screen. The page is opened from
 *   Replay rather than being a tab, so nothing is read until it is actually
 *   there, and reopening it re-reads: whatever has been played since is on it.
 */
@Composable
fun rememberStatsState(active: Boolean): Pair<StatsState, (StatsRange) -> Unit> {
    var range by rememberSaveable { mutableStateOf(StatsRange.WEEK) }
    var summary by remember { mutableStateOf<ReplaySummary?>(null) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(range, active) {
        if (!active) return@LaunchedEffect
        // Only the first read shows a spinner. Switching window must not blank
        // the page for the beat it takes to merge the files — that reads as the
        // page breaking rather than as it answering a different question.
        loading = summary == null
        summary = ListeningStats.stats(range)
        loading = false

        // Artist pictures and pages arrive after the page has been built — see
        // [ArtistFacts.revision] — so the rows are rebuilt when they do.
        ArtistFacts.revision.drop(1).collectLatest {
            delay(SETTLE_MILLIS)
            summary = ListeningStats.stats(range)
        }
    }
    return StatsState(range, summary, loading) to
        { next: StatsRange -> range = next }
}

/** How long a burst of artist lookups is allowed to settle before a rebuild. */
private const val SETTLE_MILLIS = 1_200L
