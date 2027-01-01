package com.music.bitchord.ui.screens

// The DJ's two ways in: the circle in the Listen tab's capsule row and the hero at the top of
// the Listen page. They were part of the DJ screen file until that screen was replaced with
// Auden's; they are what makes the DJ reachable at all, so they live on their own now.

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

private val Circle = 45.dp
private val PanelRadius = 12.dp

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

@Composable
private fun DjMark(size: androidx.compose.ui.unit.Dp) {
    Box(Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f)), contentAlignment = Alignment.Center) {
        Box(Modifier.size(size / 3).clip(CircleShape).background(MaterialTheme.colorScheme.surface))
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
