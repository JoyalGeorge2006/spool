package com.music.bitchord.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Dp
import coil3.compose.AsyncImage
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.produceState
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import com.music.bitchord.dj.DjHeroColor
import com.music.bitchord.dj.DjSession
import com.music.bitchord.dj.DjSetCard
import com.music.bitchord.dj.DjShelves
import com.music.bitchord.dj.DjTrack
import com.music.bitchord.dj.DjUiState

/**
 * The DJ's own page and The Set, in Spool's language.
 *
 * Numbers are the approved scale and nothing here goes off it: 12dp page gutter, panels at radius
 * 12 on one flat surface with no stroke, shadow or divider, rows 60 high with 40dp art at radius 8
 * and 12 between art and text, 24 between a section title and the panel before it and 8 between the
 * title and its own panel, 96 at the bottom so the last row clears the mini player and the bar.
 *
 * Exactly one thing on each screen is the loudest. On the page it is the ask field and the shelves;
 * on The Set it is the announcement, never the art and never the title.
 */
private val Gutter = 12.dp
private val PanelRadius = 12.dp
private val RowMin = 60.dp
private val ArtSize = 40.dp
private val ArtRadius = 8.dp
private val Circle = 45.dp

@Composable
fun DjPage(
    state: DjUiState,
    cards: List<DjSetCard>,
    momentTitle: String,
    onAsk: () -> Unit,
    onStart: (DjSetCard?) -> Unit,
    onOpenSet: () -> Unit,
    onStop: () -> Unit,
    onEntrySettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val surface = MaterialTheme.colorScheme.surface
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 96.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = Gutter, end = Gutter, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "DJ",
                    style = MaterialTheme.typography.headlineLarge.copy(fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.W700, letterSpacing = (-0.4).sp),
                )
                Spacer(Modifier.width(8.dp))
                Spacer(Modifier.weight(1f))
                // The settings page is reachable from here and from Settings; the capsule row carries
                // the DJ's own entry circle, which this page does not repeat.
                Text(
                    "Settings",
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.W600),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clickable(onClick = onEntrySettings).padding(8.dp),
                )
            }
        }

        // 1. Running card while a set is live; while it is being chosen, the same slot carries the
        // choosing state, so the card the listener tapped turns into the set rather than the page
        // jumping somewhere else. No shimmer: the rows are there, quietly.
        when {
            state.running -> item {
                RunningCard(state, onOpenSet, onStop, Modifier.padding(horizontal = Gutter))
            }
            state.choosing -> item {
                ChoosingCard(state, Modifier.padding(horizontal = Gutter))
            }
        }

        // 2. The ask field: the highest-intent action, above every shortcut.
        item {
            AskRow(onAsk, Modifier.padding(horizontal = Gutter, vertical = 12.dp))
        }

        when {
            state.problem == DjUiState.Problem.NO_LIBRARY -> item {
                EmptyCard(
                    title = "Nothing to play yet",
                    body = "The DJ builds sets from what you have played and downloaded. Play something, or download a few songs, and come back.",
                    action = "Open Library",
                    onAction = onAsk,
                    modifier = Modifier.padding(horizontal = Gutter),
                )
            }
            state.problem == DjUiState.Problem.TOO_FEW_SONGS -> item {
                EmptyCard(
                    title = "Not enough music for a set",
                    body = "A set needs at least four songs and you have ${state.sourceCount}. Play or download a few more and the DJ will have something to work with.",
                    action = "Open Library",
                    onAction = onAsk,
                    modifier = Modifier.padding(horizontal = Gutter),
                )
            }
            else -> {
                val sections = listOf(
                    DjSectionView("For you", cards.filter { it.section.name == "FOR_YOU" }),
                    DjSectionView(momentTitle, cards.filter { it.section.name == "MOMENT" }, subtitle = "Three that go well with this evening"),
                    DjSectionView("Come back to", cards.filter { it.section.name == "COME_BACK" }),
                    DjSectionView("Discover", cards.filter { it.section.name == "DISCOVER" }),
                )
                sections.forEach { section ->
                    if (section.cards.isNotEmpty()) {
                        item { SectionTitle(section.title, section.subtitle) }
                        item {
                            when {
                                section.title == momentTitle -> MomentRow(section.cards, onStart)
                                else -> PanelColumn(section.cards, onStart)
                            }
                        }
                    }
                }
            }
        }
    }
}

private class DjSectionView(val title: String, val cards: List<DjSetCard>, val subtitle: String? = null)

@Composable
private fun SectionTitle(title: String, subtitle: String?) {
    Column(Modifier.padding(start = Gutter, end = Gutter, top = 24.dp, bottom = 8.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.W700, letterSpacing = (-0.2).sp),
        )
        if (subtitle != null) {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun RunningCard(state: DjUiState, onOpen: () -> Unit, onStop: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(72.dp)
            .clip(RoundedCornerShape(PanelRadius))
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onOpen)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EqualizerMark(20.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                state.theme ?: "DJ",
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.W600),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val sub = listOfNotNull(state.songTitle, state.songArtist).joinToString(" · ")
            if (sub.isNotBlank()) {
                Text(
                    sub,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 14.sp, lineHeight = 19.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Box(
            Modifier.size(Circle).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(onClick = onStop),
            contentAlignment = Alignment.Center,
        ) { StopMark(14.dp) }
    }
}

@Composable
private fun ChoosingCard(state: DjUiState, modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(PanelRadius))
            .background(MaterialTheme.colorScheme.surface)
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            EqualizerMark(20.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    state.request.ifBlank { "Choosing a set" },
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.W600),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    if (state.choosingFrom > 0) "Choosing from ${state.choosingFrom} songs" else "Choosing from your music",
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        // Three rows where the set's songs will be. Nothing moves, nothing pulses.
        Column(Modifier.padding(top = 8.dp)) {
            repeat(3) {
                Row(Modifier.fillMaxWidth().heightIn(min = RowMin).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(ArtSize).clip(RoundedCornerShape(ArtRadius)).background(MaterialTheme.colorScheme.surfaceContainerHigh))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Box(Modifier.fillMaxWidth(0.55f).height(12.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh))
                        Spacer(Modifier.height(8.dp))
                        Box(Modifier.fillMaxWidth(0.35f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh))
                    }
                }
            }
        }
    }
}

@Composable
private fun AskRow(onAsk: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(PanelRadius))
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onAsk)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SparkMark(20.dp)
        Spacer(Modifier.width(12.dp))
        Text(
            "Ask the DJ for anything",
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 22.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PanelColumn(cards: List<DjSetCard>, onStart: (DjSetCard?) -> Unit) {
    Column(
        Modifier
            .padding(horizontal = Gutter)
            .fillMaxWidth()
            .clip(RoundedCornerShape(PanelRadius))
            .background(MaterialTheme.colorScheme.surface),
    ) {
        cards.take(5).forEach { card ->
            DjCardRow(card, onStart)
        }
    }
}

@Composable
private fun DjCardRow(card: DjSetCard, onStart: (DjSetCard?) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = RowMin)
            .clickable { onStart(card) }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DjArt(card.covers.firstOrNull(), ArtSize, ArtRadius)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                card.title(),
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.W600),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                card.reason(),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun MomentRow(cards: List<DjSetCard>, onStart: (DjSetCard?) -> Unit) {
    Row(
        Modifier.padding(horizontal = Gutter).fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        cards.take(3).forEach { card ->
            Column(Modifier.weight(1f).clickable { onStart(card) }) {
                DjArt(
                    card.covers.firstOrNull(),
                    size = null,
                    radius = PanelRadius,
                    modifier = Modifier.fillMaxWidth().aspectRatio(1.6f),
                )
                Text(
                    card.title(),
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.W600),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun EmptyCard(title: String, body: String, action: String, onAction: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(PanelRadius))
            .background(MaterialTheme.colorScheme.surface)
            .padding(16.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.W600))
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
        Text(
            action,
            style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.W600),
            modifier = Modifier.padding(top = 12.dp).clickable(onClick = onAction),
        )
    }
}

/** The Set: the announcement is the loudest thing on the screen. */
@Composable
fun TheSet(
    state: DjUiState,
    upNext: List<DjTrack>,
    covers: List<String>,
    onClose: () -> Unit,
    onReplay: () -> Unit,
    onMore: () -> Unit,
    onLess: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize().padding(horizontal = Gutter)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(Circle).clip(CircleShape).background(MaterialTheme.colorScheme.surface).clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) { Text("‹", style = MaterialTheme.typography.titleLarge) }
            Spacer(Modifier.weight(1f))
            Box(
                Modifier.size(Circle).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) { EqualizerMark(20.dp) }
        }

        // The set's art: four covers, the ones the listener is likeliest to recognise first. One cover
        // fills the square on its own; anything fewer than four tiles the cells that exist.
        Column(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(PanelRadius))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            val shown = covers.filter { it.isNotBlank() }.take(4)
            val rows = if (shown.size > 2) listOf(shown.take(2), shown.drop(2)) else listOf(shown)
            rows.forEach { row ->
                Row(Modifier.fillMaxWidth().weight(1f)) {
                    row.forEach { url ->
                        AsyncImage(
                            model = url,
                            contentDescription = null,
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier.weight(1f).fillMaxSize(),
                        )
                    }
                    // An odd row keeps its cells at half width rather than stretching one cover.
                    if (row.size == 1) Spacer(Modifier.weight(1f).fillMaxSize())
                }
            }
        }

        Text(
            state.theme ?: "DJ",
            style = MaterialTheme.typography.headlineLarge.copy(fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.W700, letterSpacing = (-0.4).sp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 20.dp),
        )
        Text(
            "The DJ · ${state.songsInSet} songs",
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
        if (state.songTitle != null) {
            Text(
                state.songTitle,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.W600),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 16.dp),
            )
            Text(
                state.songArtist.orEmpty(),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.Top) {
            Text(
                state.line ?: state.theme.orEmpty(),
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 22.sp, lineHeight = 30.sp, fontWeight = FontWeight.W600),
                modifier = Modifier.weight(1f).clickable(enabled = state.canReplay, onClick = onReplay),
            )
            if (state.canReplay) {
                Spacer(Modifier.width(12.dp))
                Box(
                    Modifier.size(Circle).clip(CircleShape).background(MaterialTheme.colorScheme.surface).clickable(onClick = onReplay),
                    contentAlignment = Alignment.Center,
                ) { SpeakerMark(20.dp) }
            }
        }

        if (upNext.isNotEmpty()) {
            Text(
                "Up next",
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.W700, letterSpacing = (-0.2).sp),
                modifier = Modifier.padding(top = 24.dp, bottom = 8.dp),
            )
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(PanelRadius)).background(MaterialTheme.colorScheme.surface)) {
                upNext.take(3).forEachIndexed { index, track ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = RowMin).padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        DjArt(track.art, ArtSize, ArtRadius)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                track.title,
                                style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.W600),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                // The why line is on the first row only: one reason is a reason, three is noise.
                                if (index == 0) "${track.artist} · ${whyLine(track)}" else track.artist,
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton("More like this", onMore, Modifier.weight(1f))
            PillButton("Less like this", onLess, Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(PanelRadius)).background(MaterialTheme.colorScheme.surface).clickable(onClick = onStop),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Text("Stop the DJ", style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.W600))
        }
    }
}

@Composable
private fun PillButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .height(44.dp)
            .clip(RoundedCornerShape(PanelRadius))
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.W600))
    }
}

/** The DJ's entry circle: Expressive container with Material You on, neutral with it off. */
@Composable
fun DjEntryCircle(live: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(Circle)
            .clip(CircleShape)
            .background(if (live) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (live) EqualizerMark(20.dp) else DjMark(20.dp)
    }
}

/**
 * The Listen tab's entry, in place of the flagged slot: the hero he approved.
 *
 * 184 tall inside the 12 gutter, radius 12, four covers edge to edge behind it, and a two-stop wash
 * over the lower band only, drawn from the dominant colour of those covers so the card belongs to
 * the set rather than to the app. The wash never reaches the top third: that stays untouched art.
 *
 * The colour is computed once per set by [DjHeroColor] and cached by the covers it came from. Until
 * it arrives, and whenever it cannot be read at all, the card keeps a neutral dark tint of the same
 * shape rather than flashing a colour that is not the set's.
 */
@Composable
fun DjListenHero(
    covers: List<String>,
    headline: String,
    live: Boolean,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val tint by produceState(initialValue = DjHeroColor.cached(covers), key1 = covers) {
        if (value == null) value = runCatching { DjHeroColor.compute(context, covers) }.getOrNull()
    }
    val bottom = tint?.let { Color(it.bottom) } ?: Color(0xE60E0E0E)
    val mid = tint?.let { Color(it.mid) } ?: Color(0x66000000)
    val shape = RoundedCornerShape(PanelRadius)

    Box(
        modifier
            .fillMaxWidth()
            .height(184.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        // The art: four covers, edge to edge, filling the card.
        Column(Modifier.fillMaxSize()) {
            val shown = covers.filter { it.isNotBlank() }.distinct().take(4)
            val rows = if (shown.size > 2) listOf(shown.take(2), shown.drop(2)) else listOf(shown)
            rows.forEach { row ->
                Row(Modifier.fillMaxWidth().weight(1f)) {
                    row.forEach { url ->
                        AsyncImage(
                            model = url,
                            contentDescription = null,
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f).fillMaxHeight())
                }
            }
        }

        // The wash: bottom-left to top-right, gone by the time it reaches the top half.
        Box(
            Modifier
                .fillMaxSize()
                .drawWithCache {
                    val brush = Brush.linearGradient(
                        colorStops = arrayOf(
                            0.00f to bottom,
                            0.38f to mid.copy(alpha = 0.78f),
                            0.70f to Color.Transparent,
                        ),
                        start = Offset(0f, size.height),
                        end = Offset(size.width, size.height * 0.42f),
                    )
                    onDrawBehind { drawRect(brush) }
                },
        )

        // The chip: its own light fill and dark ink, so it reads over any cover.
        Row(
            Modifier
                .align(Alignment.TopStart)
                .padding(12.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0xF2F1F1F1))
                .padding(horizontal = 10.dp, vertical = 5.dp),
        ) {
            Text(
                "Spool DJ",
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.W600),
                color = Color(0xFF111111),
            )
        }

        Text(
            headline,
            style = MaterialTheme.typography.headlineLarge.copy(fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.W600),
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
                .fillMaxWidth(0.74f),
        )

        // The play circle, on the baseline of the headline's last line.
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 12.dp, bottom = 12.dp)
                .size(Circle)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer)
                .clickable(onClick = onPlay),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                if (live) "▮▮" else "▸",
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, fontWeight = FontWeight.W700),
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

/** Kept so the Listen page's wiring does not change: the flag now draws the approved hero. */
@Composable
fun DjListenSlot(
    enabled: Boolean,
    covers: List<String>,
    headline: String,
    live: Boolean,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!enabled) return
    DjListenHero(covers, headline, live, onOpen, modifier.padding(horizontal = Gutter))
}

private fun DjSetCard.title(): String = subject ?: when (kind.name) {
    "FOR_YOU" -> "Made for you"
    "SURPRISE" -> "Surprise me"
    "FAVORITES" -> "Your favourites"
    "DISCOVER_NEAR" -> "Close to your taste"
    "DISCOVER_FAR" -> "Further from your usual"
    "LOST_SONGS" -> "Songs you dropped"
    "MOMENT" -> mood?.name?.lowercase()?.replaceFirstChar { it.uppercase() } ?: "Right now"
    else -> kind.name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }
}

private fun DjSetCard.reason(): String = when (kind.name) {
    "TOP_ARTIST" -> "Artist of the month · ${number ?: 0} plays this month"
    "HABITUAL_GENRE" -> "The genre you play most · ${songs} songs"
    "TOP_ALBUM", "THEME_ALBUM" -> "Album · ${number ?: songs} plays"
    "LOST_SONGS" -> if ((number ?: 0) > 0) "Not played for $number months" else "Not played in a while"
    "LOST_ARTIST" -> if ((number ?: 0) > 0) "Last played $number months ago" else "Not played in a while"
    "DISCOVER_NEAR" -> "New songs from the radio of what you play"
    "DISCOVER_FAR" -> "Further out, from songs you barely played"
    "FAVORITES" -> "The songs you keep coming back to"
    "TOP_DECADE", "THEME_DECADE" -> "The ${number}s, as you play them"
    "MOMENT" -> "Fits this part of the day"
    else -> if (songs > 0) "$songs songs" else "A set the DJ builds now"
}

private fun whyLine(track: DjTrack): String = when {
    track.plays30 >= 3 -> "${track.plays30} plays this month"
    track.plays > 0 && track.lastPlayedAt > 0 -> "you have played it ${track.plays} times"
    track.discovery -> "new to you"
    else -> "from your library"
}

/** A cover, or the flat block that stands in while it loads or when there is none. */
@Composable
private fun DjArt(url: String?, size: Dp?, radius: Dp, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(radius)
    val base = if (size != null) modifier.size(size) else modifier
    Box(base.clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
        if (!url.isNullOrBlank()) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(shape),
            )
        }
    }
}

@Composable
private fun EqualizerMark(size: androidx.compose.ui.unit.Dp) {
    Row(
        Modifier.size(size),
        horizontalArrangement = Arrangement.spacedBy(size / 12),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(0.45f, 0.8f, 1f, 0.65f).forEach { h ->
            Box(Modifier.width(size / 7).height(size * h).clip(RoundedCornerShape(size / 14)).background(MaterialTheme.colorScheme.onSurface))
        }
    }
}

@Composable
private fun DjMark(size: androidx.compose.ui.unit.Dp) {
    Box(Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f)), contentAlignment = Alignment.Center) {
        Box(Modifier.size(size / 3).clip(CircleShape).background(MaterialTheme.colorScheme.surface))
    }
}

@Composable
private fun StopMark(size: androidx.compose.ui.unit.Dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(size / 4)).background(MaterialTheme.colorScheme.onSurface))
}

@Composable
private fun SparkMark(size: androidx.compose.ui.unit.Dp) {
    Box(Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f)))
}

@Composable
private fun SpeakerMark(size: androidx.compose.ui.unit.Dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(size / 3)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f)))
}
