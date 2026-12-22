package com.music.bitchord.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.music.bitchord.R
import com.music.bitchord.data.model.ROW_ART_PX
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.data.stats.ReplaySummary
import com.music.bitchord.data.stats.StatsRange
import com.music.bitchord.ui.components.PAGE_GUTTER
import com.music.bitchord.ui.icons.BitChordIcons
import com.music.bitchord.ui.replay.formatHour
import com.music.bitchord.ui.replay.formatListening
import com.music.bitchord.ui.replay.replayCount
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

/**
 * The listening stats page.
 *
 * Everything it draws was counted by Spool on this phone — see
 * [com.music.bitchord.data.stats.ListeningStats]. Nothing is estimated and
 * nothing is filled in: a window the store cannot answer for, such as hours
 * before they were kept per day, says so rather than drawing a shape.
 *
 * ## The order of the page
 *
 * The four numbers someone opens the page for are at the top, the two things
 * they are most likely to want to play next come straight after, and the lists
 * that need reading sit below the charts. The empty and one-song states are
 * drawn by the same code as the full page rather than by a special case, which
 * is why a first play already produces a real page.
 */
@Composable
fun StatsScreen(
    state: StatsState,
    onRangeChange: (StatsRange) -> Unit,
    onPlaySong: (Song) -> Unit,
    /** Shuffle the top songs: a queue of them, in a random order. */
    onShuffleTopSongs: () -> Unit,
    onOpenArtist: (String?, String) -> Unit,
    onOpenHome: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    /** App-owned gap after the host's control clearance, never a system inset. */
    headingTopGap: Dp = 12.dp,
) {
    val scheme = MaterialTheme.colorScheme
    val summary = state.summary

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize().background(scheme.background),
        contentPadding = contentPadding,
    ) {
        item("heading") { Heading(state.range, onRangeChange, headingTopGap) }

        when {
            state.loading && summary == null -> item("loading") {
                Box(Modifier.fillMaxWidth().padding(64.dp), Alignment.Center) {
                    CircularProgressIndicator(color = scheme.onBackground.copy(alpha = 0.6f))
                }
            }

            summary == null || summary.isEmpty -> item("empty") {
                Column {
                    EmptyCard(onOpenHome)
                    Spacer(Modifier.height(18.dp))
                    Footnote(single = false)
                    Spacer(Modifier.height(28.dp))
                }
            }

            else -> {
                item("hero") { HeroCard(summary, state.range) }
                if (summary.artists.isNotEmpty()) {
                    item("favourite-artist") { FavouriteArtistCard(summary) }
                }
                if (summary.songs.isNotEmpty()) {
                    item("favourite-song") { FavouriteSongCard(summary, onPlaySong) }
                }
                if (summary.artists.isNotEmpty()) {
                    item("breakdown-title") {
                        SectionTitle(stringResource(R.string.stats_artist_breakdown))
                    }
                    item("breakdown") { Breakdown(summary) }
                }
                item("day-title") {
                    SectionTitle(stringResource(R.string.stats_listening_by_day))
                }
                item("day") { WeekdayBars(summary) }
                item("hour-title") {
                    SectionTitle(stringResource(R.string.stats_listening_by_hour))
                }
                item("hour") { HourBars(summary) }
                item("songs-title") {
                    SectionTitle(
                        text = stringResource(R.string.top_songs),
                        trailing = { ShufflePill(onShuffleTopSongs) },
                    )
                }
                item("songs") { TopSongs(summary, onPlaySong) }
                if (summary.artists.isNotEmpty()) {
                    item("artists-title") {
                        SectionTitle(stringResource(R.string.top_artists))
                    }
                    item("artists") { TopArtists(summary, onOpenArtist) }
                }
                item("footnote") { Footnote(single = summary.totalPlays <= 1) }
                item("tail") { Spacer(Modifier.height(28.dp)) }
            }
        }
    }
}

// ── Head ────────────────────────────────────────────────────────────────────

@Composable
private fun Heading(range: StatsRange, onRangeChange: (StatsRange) -> Unit, topGap: Dp) {
    Column(Modifier.fillMaxWidth().padding(horizontal = PAGE_GUTTER + 4.dp)) {
        Spacer(Modifier.height(topGap))
        Text(
            text = stringResource(R.string.stats),
            style = MaterialTheme.typography.displayLarge,
            fontWeight = FontWeight.W800,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(14.dp))
        RangeChips(range, onRangeChange)
        Spacer(Modifier.height(18.dp))
    }
}

/** The six windows, three to a row. */
private val RANGE_ROWS = listOf(
    listOf(StatsRange.WEEK, StatsRange.MONTH, StatsRange.THREE_MONTHS),
    listOf(StatsRange.SIX_MONTHS, StatsRange.YEAR, StatsRange.ALL_TIME),
)

@Composable
private fun RangeChips(selected: StatsRange, onSelect: (StatsRange) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        RANGE_ROWS.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { range ->
                    val on = range == selected
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(50))
                            .background(if (on) scheme.onBackground else scheme.surfaceContainerLow)
                            .clickable { onSelect(range) }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = range.chipText(),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (on) scheme.background else scheme.onSurface,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatsRange.chipText(): String = stringResource(
    when (this) {
        StatsRange.WEEK -> R.string.stats_range_week
        StatsRange.MONTH -> R.string.stats_range_month
        StatsRange.THREE_MONTHS -> R.string.stats_range_three_months
        StatsRange.SIX_MONTHS -> R.string.stats_range_six_months
        StatsRange.YEAR -> R.string.stats_range_year
        StatsRange.ALL_TIME -> R.string.stats_range_all
    },
)

/** `3h 42m`: hours and minutes together, because "3 hours" hides the 42. */
private fun formatSpan(context: android.content.Context, ms: Long): String {
    val minutes = ms / 60_000
    return context.getString(R.string.hours_minutes_short, minutes / 60, minutes % 60)
}

@Composable
private fun HeroCard(summary: ReplaySummary, range: StatsRange) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    Column(
        Modifier
            .padding(horizontal = PAGE_GUTTER + 4.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(scheme.surfaceContainerLow)
            .padding(20.dp),
    ) {
        Text(
            text = stringResource(R.string.stats_time_listened),
            style = MaterialTheme.typography.labelLarge,
            color = scheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = formatSpan(context, summary.totalMs),
            style = MaterialTheme.typography.displayMedium.copy(fontSize = 44.sp, lineHeight = 48.sp),
            fontWeight = FontWeight.Bold,
            color = scheme.onSurface,
        )
        Text(
            text = range.chipText() + " · " +
                context.replayCount(summary.totalPlays, R.plurals.replay_play_count),
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth()) {
            val tiles = listOf(
                summary.totalPlays.toString() to stringResource(R.string.stats_plays),
                summary.distinctSongs.toString() to stringResource(R.string.songs),
                summary.distinctArtists.toString() to stringResource(R.string.artists),
                summary.distinctAlbums.toString() to stringResource(R.string.albums),
            )
            tiles.forEachIndexed { index, (value, label) ->
                if (index > 0) {
                    Box(Modifier.width(1.dp).height(30.dp).background(scheme.outlineVariant))
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = value,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun FavouriteArtistCard(summary: ReplaySummary) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val artist = summary.artists.firstOrNull() ?: return
    Row(
        Modifier
            .padding(top = 14.dp, start = PAGE_GUTTER + 4.dp, end = PAGE_GUTTER + 4.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(scheme.surfaceContainerLow)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(artist.artworkUrl, artist.title, 56, circle = true)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.stats_favourite_artist),
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
            )
            Text(
                text = artist.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = formatListening(context, artist.ms) + " · " +
                    context.replayCount(artist.plays, R.plurals.replay_play_count),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun FavouriteSongCard(summary: ReplaySummary, onPlaySong: (Song) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val song = summary.songs.firstOrNull()?.song ?: return
    Row(
        Modifier
            .padding(top = 10.dp, start = PAGE_GUTTER + 4.dp, end = PAGE_GUTTER + 4.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(scheme.surfaceContainerLow)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(song.thumbnailUrl, song.title, 56)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.stats_favourite_song),
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
            )
            Text(
                text = song.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = listOfNotNull(
                    song.artist.takeIf { it.isNotBlank() },
                    song.durationText?.takeIf { it.isNotBlank() },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(scheme.onBackground)
                .clickable { onPlaySong(song) },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = BitChordIcons.Play,
                contentDescription = stringResource(R.string.play),
                tint = scheme.background,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

// ── Charts ──────────────────────────────────────────────────────────────────

@Composable
private fun Breakdown(summary: ReplaySummary) {
    val scheme = MaterialTheme.colorScheme
    val total = summary.totalMs.coerceAtLeast(1L)
    Column(
        Modifier.padding(horizontal = PAGE_GUTTER + 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        summary.artists.take(BREAKDOWN_ROWS).forEach { artist ->
            val share = (artist.ms.toFloat() / total.toFloat()).coerceIn(0f, 1f)
            Column {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = artist.title,
                        style = MaterialTheme.typography.bodyLarge,
                        color = scheme.onSurface,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${(share * 100).toInt()}%",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(scheme.surfaceContainerHighest),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(share)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(3.dp))
                            .background(scheme.onBackground),
                    )
                }
            }
        }
    }
}

/** "12 am", "6 pm": the hour chart's four axis labels, in the reader's locale. */
private fun axisHour(hour: Int): String =
    java.time.LocalTime.of(hour, 0)
        .format(java.time.format.DateTimeFormatter.ofPattern("h a", Locale.getDefault()))
        .lowercase(Locale.getDefault())

@Composable
private fun WeekdayBars(summary: ReplaySummary) {
    val scheme = MaterialTheme.colorScheme
    val values = summary.weekdayMs.takeIf { it.size == 7 } ?: return
    val total = values.sum()
    val peak = if (total > 0) values.indices.maxByOrNull { values[it] } else null
    val max = values.maxOrNull()?.coerceAtLeast(1L) ?: 1L
    val locale = Locale.getDefault()
    Column(Modifier.padding(horizontal = PAGE_GUTTER + 4.dp)) {
        if (total <= 0) {
            Note(stringResource(R.string.stats_no_days_yet))
            return@Column
        }
        Row(
            Modifier.fillMaxWidth().height(120.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            values.forEachIndexed { index, ms ->
                val fraction = (ms.toFloat() / max.toFloat()).coerceAtLeast(0.04f)
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight(fraction)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (index == peak) scheme.onBackground else scheme.surfaceContainerHighest),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            values.forEachIndexed { index, _ ->
                Text(
                    text = weekdayAt(index).getDisplayName(TextStyle.NARROW, locale),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (index == peak) scheme.onSurface else scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        if (peak != null) {
            Note(
                stringResource(
                    R.string.stats_most_active,
                    weekdayAt(peak).getDisplayName(TextStyle.FULL, locale),
                ),
            )
        }
    }
}

/**
 * The weekday at [index], where 0 is Sunday.
 *
 * [DayOfWeek.of] counts Monday as 1 and Sunday as 7, while the chart is drawn
 * Sunday first — the order the letters S M T W T F S read in — so the one index
 * that has to be turned round is Sunday's.
 */
private fun weekdayAt(index: Int): DayOfWeek = DayOfWeek.of(if (index == 0) 7 else index)

@Composable
private fun HourBars(summary: ReplaySummary) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val values = summary.hourOfDay.takeIf { it.size == 24 } ?: return
    val total = values.sum()
    val peak = if (total > 0) values.indices.maxByOrNull { values[it] } else null
    val max = values.maxOrNull()?.coerceAtLeast(1L) ?: 1L
    Column(Modifier.padding(horizontal = PAGE_GUTTER + 4.dp)) {
        if (total <= 0) {
            Note(stringResource(R.string.stats_hours_not_kept_yet))
            return@Column
        }
        Row(
            Modifier.fillMaxWidth().height(96.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            values.forEachIndexed { index, ms ->
                val fraction = (ms.toFloat() / max.toFloat()).coerceAtLeast(0.03f)
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight(fraction)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (index == peak) scheme.onBackground else scheme.surfaceContainerHighest),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth()) {
            listOf(0, 6, 12, 18).map { axisHour(it) }.forEach { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        if (peak != null) {
            Note(stringResource(R.string.stats_most_active, formatHour(context, peak)))
        }
    }
}

// ── Lists ───────────────────────────────────────────────────────────────────

@Composable
private fun TopSongs(summary: ReplaySummary, onPlaySong: (Song) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    Column(
        Modifier.padding(horizontal = PAGE_GUTTER + 4.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        summary.songs.take(TOP_ROWS).forEachIndexed { index, entry ->
            Row(
                Modifier.fillMaxWidth().clickable { onPlaySong(entry.song) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Rank(index + 1)
                Cover(entry.song.thumbnailUrl, entry.song.title, 44)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = entry.song.title,
                        style = MaterialTheme.typography.bodyLarge,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = entry.song.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = context.replayCount(entry.plays, R.plurals.replay_play_count),
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun TopArtists(summary: ReplaySummary, onOpenArtist: (String?, String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    Column(
        Modifier.padding(horizontal = PAGE_GUTTER + 4.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        summary.artists.take(TOP_ROWS).forEachIndexed { index, artist ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { onOpenArtist(artist.browseId, artist.title) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Rank(index + 1)
                Cover(artist.artworkUrl, artist.title, 44, circle = true)
                Spacer(Modifier.width(12.dp))
                Text(
                    text = artist.title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = scheme.onSurface,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = formatListening(context, artist.ms),
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ShufflePill(onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(scheme.onBackground)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = BitChordIcons.Shuffle,
            contentDescription = null,
            tint = scheme.background,
            modifier = Modifier.size(14.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = stringResource(R.string.shuffle),
            style = MaterialTheme.typography.labelLarge,
            color = scheme.background,
        )
    }
}

// ── States and pieces ───────────────────────────────────────────────────────

@Composable
private fun EmptyCard(onOpenHome: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier
            .padding(horizontal = PAGE_GUTTER + 4.dp, vertical = 8.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(scheme.surfaceContainerLow)
            .padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(8.dp))
        Icon(
            imageVector = BitChordIcons.MusicNote,
            contentDescription = null,
            tint = scheme.onSurfaceVariant,
            modifier = Modifier.size(34.dp),
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = stringResource(R.string.stats_nothing_counted),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = scheme.onSurface,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.stats_empty_body),
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(18.dp))
        Box(
            Modifier
                .clip(RoundedCornerShape(50))
                .background(scheme.onBackground)
                .clickable(onClick = onOpenHome)
                .padding(horizontal = 18.dp, vertical = 10.dp),
        ) {
            Text(
                text = stringResource(R.string.stats_open_home),
                style = MaterialTheme.typography.labelLarge,
                color = scheme.background,
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun Footnote(single: Boolean) {
    Text(
        text = stringResource(
            if (single) R.string.stats_footnote_single else R.string.stats_footnote,
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 22.dp, start = PAGE_GUTTER + 4.dp, end = PAGE_GUTTER + 4.dp),
    )
}

@Composable
private fun SectionTitle(text: String, trailing: (@Composable () -> Unit)? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = PAGE_GUTTER + 4.dp, end = PAGE_GUTTER + 4.dp, top = 26.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
        )
        trailing?.invoke()
    }
}

@Composable
private fun Note(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun Rank(rank: Int) {
    Text(
        text = rank.toString(),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.width(20.dp),
    )
}

/** A row's artwork, or the first letter of its name when there is none. */
@Composable
private fun Cover(url: String?, title: String, size: Int, circle: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    val shape = if (circle) CircleShape else RoundedCornerShape(10.dp)
    if (url != null) {
        AsyncImage(
            model = url.artworkAt(ROW_ART_PX),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(size.dp).clip(shape),
        )
    } else {
        Box(
            Modifier
                .size(size.dp)
                .clip(shape)
                .background(scheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = title.trim().take(1).uppercase(Locale.getDefault()),
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onSurfaceVariant,
            )
        }
    }
}

/** How many artists the breakdown lists, and how many rows each chart shows. */
private const val BREAKDOWN_ROWS = 5
private const val TOP_ROWS = 5
