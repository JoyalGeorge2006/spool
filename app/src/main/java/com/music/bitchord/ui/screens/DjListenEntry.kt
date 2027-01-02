package com.music.bitchord.ui.screens

// The DJ's two ways in from the Listen page: the circle in the capsule row and the card under Top
// Picks. Neither is part of Auden's DJ, which is a page of its own; they are the glue that makes it
// reachable from where Spool's listeners already are. The card draws the DJ's own mesh and hands the
// press to the session, so it holds no state of its own.

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.ui.player.DjMeshPalettes
import com.music.bitchord.ui.player.MESH_CYCLE_MILLIS
import com.music.bitchord.ui.player.MeshGradientBackground
import com.music.bitchord.ui.player.cyclingMeshPalette

private val Circle = 45.dp
private val PanelRadius = 12.dp
private val HeroHeight = 132.dp

/** The DJ's circle in the Listen tab's capsule row. Lit while a set runs. */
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
 * The card under Top Picks: the DJ's own colours, the line it is playing, and one control that starts
 * it or stops it. The whole card is the control, so the press cannot miss.
 */
@Composable
fun DjListenHero(
    headline: String,
    live: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 0.985f else 1f, label = "djHeroPress")
    val shape = RoundedCornerShape(PanelRadius)

    Box(
        modifier
            .fillMaxWidth()
            .height(HeroHeight)
            .scale(press)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(interactionSource = source, indication = null) { if (live) onStop() else onStart() },
    ) {
        MeshGradientBackground(
            palette = cyclingMeshPalette(DjMeshPalettes),
            modifier = Modifier.fillMaxSize(),
            driftMillis = 6_000,
            blurRadius = 28.dp,
            colorFadeMillis = MESH_CYCLE_MILLIS,
        )
        Row(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(start = 16.dp, end = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                headline,
                color = Color.White,
                fontSize = 20.sp,
                lineHeight = 26.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Box(
                Modifier
                    .padding(start = 12.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .heightIn(min = 40.dp)
                    .width(84.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (live) "Stop" else "Start",
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        Row(
            Modifier
                .align(Alignment.TopStart)
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            EqualizerMark(14.dp)
            Text(
                "Spool DJ",
                color = Color.White.copy(alpha = 0.9f),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun DjMark(size: Dp) {
    Box(
        Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f)),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(size / 3).clip(CircleShape).background(MaterialTheme.colorScheme.surface))
    }
}

@Composable
private fun EqualizerMark(size: Dp) {
    Row(
        Modifier.size(size),
        horizontalArrangement = Arrangement.spacedBy(size / 12),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(0.45f, 0.8f, 1f, 0.65f).forEach { h ->
            Box(
                Modifier
                    .width(size / 7)
                    .height(size * h)
                    .clip(RoundedCornerShape(size / 14))
                    .background(MaterialTheme.colorScheme.onSurface),
            )
        }
    }
}
