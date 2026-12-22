package com.music.bitchord.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalConfiguration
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
    /**
     * The busiest day of the last twelve weeks, in minutes: the top of the
     * scale. Levels are relative to it rather than to the month on screen, so a
     * quiet month and a heavy one are not drawn with the same brightest cell.
     */
    busiestMinutes: Long = 0L,
) {
    val scheme = MaterialTheme.colorScheme
    val today = remember { LocalDate.now() }
    val offset = month.atDay(1).dayOfWeek.value - 1
    val length = month.lengthOfMonth()
    val rows = ceil((offset + length) / 7.0).toInt()
    val minutes = remember(days) { days.values.sum() / 60_000L }
    val locale = remember { Locale.getDefault() }

    fun step(level: Int): Color = when (level) {
        // A day with nothing listened is outside the scale entirely: it is a
        // faint placeholder so the month keeps its shape, never a box of the
        // same weight as a day with minutes.
        0 -> scheme.surfaceContainerHigh.copy(alpha = 0.35f)
        1 -> scheme.primary.copy(alpha = 0.30f)
        2 -> scheme.primary.copy(alpha = 0.50f)
        3 -> scheme.primary.copy(alpha = 0.72f)
        else -> scheme.primary
    }

    fun levelOf(ms: Long): Int {
        val min = ms / 60_000L
        if (min < 1) return 0
        if (busiestMinutes <= 0L) return 1
        // ceil(minutes * 4 / busiest), capped at 4: the busiest day in the
        // window is the darkest cell, a day a quarter as heavy is the lightest
        // shade above empty. Absolute thresholds made a quiet month look
        // exactly like a heavy one.
        val scaled = (min * 4 + busiestMinutes - 1) / busiestMinutes
        return scaled.coerceIn(1L, 4L).toInt()
    }

    val enter = remember(month) { Animatable(0f) }
    LaunchedEffect(month) {
        enter.animateTo(1f, spring(dampingRatio = 1f, stiffness = 3800f))
    }

    val threshold = with(LocalDensity.current) { SWIPE_THRESHOLD.toPx() }
    // One cell size for the whole card, derived from the width rather than
    // fixed: seven columns plus six equal gutters fill the content box exactly,
    // so the grid's first column sits on the same left edge as the month name
    // and its last column ends on the same right edge as the chevrons. A fixed
    // 40dp cell left the grid short and gave the card four different margins.
    // The card's own padding is part of the arithmetic: page margin 16, card
    // padding 14, six 6dp gutters, and what is left over is seven cells of
    // 42.0dp exactly. Change any one of these and the other four have to move
    // with it, which is why they are named rather than inlined.
    val contentWidth = LocalConfiguration.current.screenWidthDp.dp - PAGE_GUTTER * 2 - CARD_PADDING * 2
    val cellSize = ((contentWidth - CELL_GAP * 6) / 7).coerceAtLeast(28.dp)

    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = PAGE_GUTTER)
            .clip(RoundedCornerShape(CARD_RADIUS).continuous())
            .background(scheme.background)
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
            .padding(CARD_PADDING),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            // The month name sits on the card's own left edge, the same one the
            // total, the first column and the legend use. Both chevrons live on
            // the right edge so the title is not pushed in by one of them.
            Text(
                text = DateTimeFormatter.ofPattern("MMMM yyyy", locale).format(month),
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            MonthChevron(back = true, enabled = true) { onMonthChange(month.minusMonths(1)) }
            MonthChevron(back = false, enabled = true) { onMonthChange(month.plusMonths(1)) }
        }
        Text(
            // The number says what it is. A bare total at the top right was one
            // of the things he could not read.
            text = stringResource(
                Res.string.listening_minutes_labelled,
                NumberFormat.getIntegerInstance(locale).format(minutes),
            ),
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp),
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(CELL_GAP)) {
            for (day in DayOfWeek.entries) {
                Text(
                    text = day.getDisplayName(TextStyle.NARROW, locale),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(cellSize),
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
                        if (dayNumber !in 1..length) {
                            // A day this month does not have still occupies its
                            // column. Emitting nothing here shifted every later
                            // cell left by the month's leading offset, so the
                            // grid sat under the wrong weekday letters: the 1st
                            // of a month starting on a Tuesday drew under M.
                            Spacer(Modifier.size(cellSize))
                        } else {
                            val date = month.atDay(dayNumber)
                            val future = date.isAfter(today)
                            val shape = RoundedCornerShape(CELL_CORNER).continuous()
                            Box(
                                Modifier
                                    .size(cellSize)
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
                        .clip(RoundedCornerShape(3.dp).continuous())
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

/** One month back or forward. The swipe still works; this makes it visible. */
@Composable
private fun MonthChevron(back: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (back) "\u2039" else "\u203A",
            style = MaterialTheme.typography.titleLarge,
            color = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.outline,
        )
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
fun LibraryListeningMap(modifier: Modifier = Modifier) {
    val current = remember { YearMonth.now() }
    var monthKey by rememberSaveable { mutableStateOf(current.toString()) }
    val month = remember(monthKey) { runCatching { YearMonth.parse(monthKey) }.getOrElse { current } }
    var days by remember(month) { mutableStateOf<Map<Int, Long>>(emptyMap()) }
    // The top of the shade scale: the busiest day of the trailing twelve weeks,
    // not of the month on screen.
    var busiestMinutes by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { busiestMinutes = ListeningStats.busiestDayMinutes() }
    LaunchedEffect(month) {
        days = ListeningStats.days(month)
    }
    ListeningMonthMap(
        month = month,
        days = days,
        busiestMinutes = busiestMinutes,
        onMonthChange = { next ->
            // Never into the future, and no further back than the history the
            // stats folder keeps (36 months).
            if (!next.isAfter(current) && !next.isBefore(current.minusMonths(35))) monthKey = next.toString()
        },
        modifier = modifier,
    )
}

/** The approved numbers: 16 page margin, 14 card padding, 42 cell, 6 gutter, 6 and 18 radii. */
private val CARD_PADDING = 14.dp
private val CARD_RADIUS = 18.dp
private val CELL_SIZE = 42.dp
private val CELL_GAP = 6.dp
private val CELL_CORNER = 6.dp
private val SWIPE_THRESHOLD = 48.dp
