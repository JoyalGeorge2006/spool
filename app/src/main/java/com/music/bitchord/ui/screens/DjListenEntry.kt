package com.music.bitchord.ui.screens

// The DJ's two ways in: the circle in the Listen tab's capsule row and the hero at the top of
// the Listen page. They were part of the DJ screen file until that screen was replaced with
// Auden's; they are what makes the DJ reachable at all, so they live on their own now.

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.draw.scale
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import com.music.bitchord.R
import com.music.bitchord.ui.player.DjMeshPalettes
import com.music.bitchord.ui.player.DjRing
import com.music.bitchord.ui.player.MESH_CYCLE_MILLIS
import com.music.bitchord.ui.player.MeshGradientBackground
import com.music.bitchord.ui.player.cyclingMeshPalette

private val Circle = 45.dp
private val PanelRadius = 12.dp
private val HeroHeight = 184.dp

/** The ink the DJ's own controls are drawn in on white, as Auden's hero does. */
private val Ink = Color(0xFF14121C)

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
 * The DJ's way in at the top of Listen: the card that has to read as a DJ before it reads as anything else.
 *
 * What is behind it is a gradient and nothing else: the DJ's own palette, cycling, with no artwork, no
 * covers and no colours taken from a song. The earlier version drew no background of its own at all - only
 * four cover images - so a listener who had never started a set, and so had no covers from the session,
 * saw a flat black rectangle with three words on it.
 *
 * The ring is [DjRing] talking, which drives itself from its own clock, so it moves whether or not there
 * is any sound to react to. The wash under the words is the only dark thing on the card, and it is there
 * to keep white text legible over a bright gradient, not to stand in for the colour.
 *
 * The card is the control, not the button inside it. Tapping anywhere starts the DJ, or stops it while a
 * set runs, and the whole card takes the press: it dips and lifts a wash for as long as the finger is
 * down, so it reads as one surface. The Start pill is the visible affordance and is deliberately not
 * clickable itself, so the two can never fire twice or swallow each other's taps.
 */
@Composable
fun DjListenHero(
    headline: String,
    live: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(PanelRadius)
    // The DJ's own colours, cycling. No artwork, no sleeve, nothing of the listener's music in it.
    val palette = cyclingMeshPalette(DjMeshPalettes)
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 0.985f else 1f, label = "djHeroPress")

    Box(
        modifier
            .fillMaxWidth()
            .height(HeroHeight)
            .scale(press)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(interactionSource = source, indication = null) { if (live) onStop() else onStart() },
    ) {
        // The colour: a real mesh, composed, behind everything.
        MeshGradientBackground(
            palette = palette,
            modifier = Modifier.fillMaxSize(),
            driftMillis = 6_000,
            blurRadius = 28.dp,
            colorFadeMillis = MESH_CYCLE_MILLIS,
        )

        // Legibility only: the card's lower-left corner darkened enough for white words to sit on it.
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    androidx.compose.ui.graphics.Brush.linearGradient(
                        0f to Color.Black.copy(alpha = 0.10f),
                        0.45f to Color.Black.copy(alpha = 0.34f),
                        1f to Color.Black.copy(alpha = 0.62f),
                    ),
                ),
        )

        // The press, across the whole card: one control, and it says so while the finger is down.
        if (pressed) {
            Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.07f)))
        }

        // The ring, over the mesh and to the right of the words.
        DjRing(
            level = { 0f },
            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 6.dp).size(150.dp),
            talking = true,
        )

        Column(
            Modifier
                .align(Alignment.CenterStart)
                .padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 132.dp),
        ) {
            Row(
                Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xF2F2F0))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Text(
                    "Spool DJ",
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.W600),
                    color = Ink,
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                headline,
                style = MaterialTheme.typography.headlineLarge.copy(fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold),
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(12.dp))
            // The affordance, not a second control: the card above takes the tap.
            StartPill(live = live)
        }
    }
}

/**
 * Start when idle, Stop when running: one button, the way section 5 of the playbook asks for, and white on
 * whatever the mesh happens to be so it is the same button in light and in dark.
 */
@Composable
private fun StartPill(live: Boolean) {
    Row(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .background(Color.White)
            .padding(start = 14.dp, end = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (live) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
            contentDescription = null,
            tint = Ink,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            stringResource(if (live) R.string.dj_stop else R.string.dj_start),
            color = Ink,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
        )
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
