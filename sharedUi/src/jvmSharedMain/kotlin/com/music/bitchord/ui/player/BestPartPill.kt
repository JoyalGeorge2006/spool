package com.music.bitchord.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.data.model.Song
import com.music.bitchord.playback.PlaybackPosition
import com.music.bitchord.sharedui.resources.Res
import com.music.bitchord.sharedui.resources.best_part
import com.music.bitchord.sharedui.resources.best_part_description
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.haptics.rememberHaptics
import com.music.bitchord.ui.icons.BitChordIcons
import org.jetbrains.compose.resources.stringResource

/** How far before the best part the button still offers it. */
private const val AHEAD_SLACK_MS = 4_000L

/** How long after the best part a playhead still counts as having reached it. */
private const val HEARD_WINDOW_MS = 20_000L

private const val FADE_MS = 220

/**
 * The chip's fill over artwork.
 *
 * 30% black was a let-through tint, and on dark artwork that is the right thing:
 * the cover still reads through it. On a pale cover it composites to a mid grey
 * and white type on it measures 2.3:1 — under even the 3:1 floor for large text.
 * 62% keeps the cover readable through the chip and puts the label above 8:1 on
 * the same cover.
 */
private const val PILL_INK = 0.62f

/** The chip's hairline, so it keeps an edge where the cover behind it is dark. */
private const val PILL_HAIRLINE = 0.30f

/** Lifts the chip off a pale cover. Invisible on a dark one, which is the point. */
private val PILL_SHADOW = 6.dp

/**
 * BitChord's Best Part button: a chip on the artwork that takes the listener to
 * the stretch other people replay most, and then gets out of the way for the
 * rest of that track.
 *
 * The moment itself is not worked out here — [PlayerPlatform.host]'s
 * bestPartMs answers it from YouTube's replay curve, then the chorus in synced
 * lyrics, and says nothing when neither knows. No answer, no button.
 */
@Composable
internal fun BestPartPill(
    song: Song,
    position: PlaybackPosition,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val enabled by PlayerPlatform.host.settings.showBestPart.collectAsStateWithLifecycle()
    if (!enabled) return
    val start by produceState<Long?>(null, song.videoId) {
        value = runCatching { PlayerPlatform.host.bestPartMs(song) }.getOrNull()
    }
    // Remembered per track: having been heard is what puts the button away.
    var heard by remember(song.videoId) { mutableStateOf(false) }
    val at = start
    // Read through derivedStateOf, so the pill recomposes as the playhead
    // crosses the best part, not on every tick of it.
    val ahead by remember(at, position) {
        derivedStateOf { at != null && position.positionMs < at - AHEAD_SLACK_MS }
    }
    val reaching by remember(at, position) {
        // Only a playhead inside the best part counts as hearing it. Further on
        // is a reading left over from the last track, or a skip past it, and
        // the button should come back for a seek to before it.
        derivedStateOf { at != null && position.positionMs in (at - AHEAD_SLACK_MS)..(at + HEARD_WINDOW_MS) }
    }
    LaunchedEffect(reaching) { if (reaching) heard = true }
    // Not while Automix is mixing into the next track: what is ahead then is
    // the next song, not this one's best part.
    val mixing by PlayerPlatform.host.settings.smartMixInProgress.collectAsStateWithLifecycle()

    val haptics = rememberHaptics()
    val chrome = LocalPlayerChrome.current
    val label = stringResource(Res.string.best_part)
    val description = stringResource(Res.string.best_part_description)
    AnimatedVisibility(
        visible = at != null && ahead && !heard && !mixing,
        enter = fadeIn(tween(FADE_MS)),
        exit = fadeOut(tween(FADE_MS)),
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .shadow(PILL_SHADOW, CircleShape)
                .clip(CircleShape)
                // Dark enough to carry white type on any cover, still a tint rather
                // than a band: see PILL_INK for the measurement that set it.
                .background(Color.Black.copy(alpha = PILL_INK))
                .border(0.5.dp, chromeWhite(PILL_HAIRLINE), CircleShape)
                .additiveChrome(chrome)
                .clickable(role = Role.Button) {
                    val target = at ?: return@clickable
                    haptics.play(Haptic.Tap)
                    heard = true
                    onSeek(target)
                }
                .semantics { contentDescription = description }
                .padding(start = 12.dp, end = 15.dp, top = 7.dp, bottom = 7.dp),
        ) {
            Icon(
                imageVector = BitChordIcons.MusicNote,
                contentDescription = null,
                tint = chromeWhite(1f),
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = chromeWhite(1f),
            )
        }
    }
}
