package com.music.bitchord.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.stats.ListeningStats
import com.music.bitchord.sharedui.resources.*
import org.jetbrains.compose.resources.stringResource
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.ceil

/**
 * One month of listening, drawn as a calendar.
 *
 * A month is a shape people already know how to read, and seven columns leave
 * cells big enough to see a pattern in, which a year or a half-year strip on a
 * phone does not. The month changes by swiping, and the year is reached by
 * swiping back through it, so the screen needs no arrows of its own.
 *
 * The shading is minutes heard, in four steps of the theme's primary: under
 * ten, under thirty, under an hour, an hour or more. Days with nothing are
 * [MaterialTheme.colorScheme.surfaceContainerHigh]; days still to come are the
 * same tone held back, so the month keeps its shape without pretending to have
 * listened to them.
 *
 * One animation, on the whole grid, when the month changes: it fades and scales
 * in on the effects spring. Cells never animate on their own, because a grid
 * that ripples on every recomposition reads as noise rather than as data.
 */
@Composable
fun ListeningMonthMap(
    month: YearMonth,
    days: Map<Int, Long>,
    onMonthChange: (YearMonth) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val today = remember { LocalDate.now() }
    val offset = month.atDay(1).dayOfWeek.value - 1
    val length = month.lengthOfMonth()
    val rows = ceil((offset + length) / 7.0).toInt()
    val minutes = remember(days) { days.values.sum() / 60_000L }
    val locale = remember { Locale.getDefault() }

    fun step(level: Int): Color = when (level) {
        0 -> scheme.surfaceContainerHigh
        1 -> scheme.primary.copy(alpha = 0.30f)
        2 -> scheme.primary.copy(alpha = 0.50f)
        3 -> scheme.primary.copy(alpha = 0.72f)
        else -> scheme.primary
    }

    fun levelOf(ms: Long): Int {
        val min = ms / 60_000L
        return when {
            min < 1 -> 0
            min < 10 -> 1
            min < 30 -> 2
            min < 60 -> 3
            else -> 4
        }
    }

    val enter = remember(month) { Animatable(0f) }
    LaunchedEffect(month) {
        enter.animateTo(1f, spring(dampingRatio = 1f, stiffness = 3800f))
    }

    val threshold = with(LocalDensity.current) { SWIPE_THRESHOLD.toPx() }

    Column(
        modifier
            .fillMaxWidth()
            .pointerInput(month) {
                var dragged = 0f
                detectHorizontalDragGestures(
                    onDragEnd = {
                        if (dragged <= -threshold) onMonthChange(month.plusMonths(1))
                        else if (dragged >= threshold) onMonthChange(month.minusMonths(1))
                        dragged = 0f
                    },
                    onDragCancel = { dragged = 0f },
                ) { _, dx -> dragged += dx }
            }
            .padding(horizontal = PAGE_GUTTER),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = DateTimeFormatter.ofPattern("MMMM yyyy", locale).format(month),
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(
                    Res.string.listening_minutes_short,
                    NumberFormat.getIntegerInstance(locale).format(minutes),
                ),
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(CELL_GAP)) {
            for (day in DayOfWeek.entries) {
                Text(
                    text = day.getDisplayName(TextStyle.NARROW, locale),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(CELL_SIZE),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Column(
            Modifier.graphicsLayer {
                alpha = enter.value
                val scale = 0.96f + 0.04f * enter.value
                scaleX = scale
                scaleY = scale
            },
        ) {
            for (row in 0 until rows) {
                Row(horizontalArrangement = Arrangement.spacedBy(CELL_GAP)) {
                    for (column in 0 until 7) {
                        val dayNumber = row * 7 + column - offset + 1
                        if (dayNumber in 1..length) {
                            val date = month.atDay(dayNumber)
                            val future = date.isAfter(today)
                            val shape = RoundedCornerShape(CELL_CORNER)
                            Box(
                                Modifier
                                    .size(CELL_SIZE)
                                    .clip(shape)
                                    .background(
                                        if (future) scheme.surfaceContainerHigh.copy(alpha = 0.4f)
                                        else step(levelOf(days[dayNumber] ?: 0L)),
                                    )
                                    .then(
                                        if (date == today) Modifier.border(1.5.dp, scheme.onSurfaceVariant, shape)
                                        else Modifier,
                                    ),
                            )
                        } else {
                            // Keeps the first and last weeks in their weekday
                            // columns: the calendar is only readable if the 1st
                            // lands under the right letter.
                            Spacer(Modifier.size(CELL_SIZE))
                        }
                    }
                }
                if (row != rows - 1) Spacer(Modifier.height(CELL_GAP))
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(
                text = stringResource(Res.string.less),
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
            )
            for (level in 0..4) {
                Box(
                    Modifier
                        .size(12.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(step(level)),
                )
            }
            Text(
                text = stringResource(Res.string.more),
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * The Library page's map, reading this device's own listening.
 *
 * The month is kept as a string so it survives a rotation; the days are re-read
 * whenever the month changes and never cached across it, since a month that
 * moves backwards in time must show what that month actually held.
 */
@Composable
/**
 * How often the current day's cell may be re-read while music plays.
 *
 * The sampler records a sample every few seconds; redrawing on each one would
 * re-read and re-parse the month that often for a cell that has four states.
 * A minute is the shortest interval at which the cell can honestly change.
 */
internal const val LIVE_MINUTES_MS = 60_000L

/**
 * [revision]'s samples, reduced to at most one every [intervalMs].
 *
 * The first value is dropped: it is the counter as it stood when collection
 * began, and the caller has just read the month for itself. Values that arrive
 * while a read is being waited out collapse into the next one, so a burst of
 * samples costs a single redraw and never a queue of them.
 */
internal fun Flow<Long>.liveMinutes(intervalMs: Long = LIVE_MINUTES_MS): Flow<Unit> =
    drop(1).conflate().map {
        delay(intervalMs)
        Unit
    }

fun LibraryListeningMap(modifier: Modifier = Modifier) {
    val current = remember { YearMonth.now() }
    var monthKey by rememberSaveable { mutableStateOf(current.toString()) }
    val month = remember(monthKey) { runCatching { YearMonth.parse(monthKey) }.getOrElse { current } }
    var days by remember(month) { mutableStateOf<Map<Int, Long>>(emptyMap()) }
    LaunchedEffect(month) {
        days = ListeningStats.days(month)
        // Only the month being listened to moves. A month he has swiped back to
        // is history and is read once; today keeps following the clock.
        if (month == current) {
            ListeningStats.revision.liveMinutes().collect {
                days = ListeningStats.daysWritten(month)
            }
        }
    }
    ListeningMonthMap(
        month = month,
        days = days,
        onMonthChange = { next ->
            // Never into the future, and no further back than the history the
            // stats folder keeps (36 months).
            if (!next.isAfter(current) && !next.isBefore(current.minusMonths(35))) monthKey = next.toString()
        },
        modifier = modifier,
    )
}

/** 46dp is the widest seven columns fit inside the page's 16dp margins. */
private val CELL_SIZE = 46.dp
private val CELL_GAP = 6.dp
private val CELL_CORNER = 4.dp
private val SWIPE_THRESHOLD = 48.dp
