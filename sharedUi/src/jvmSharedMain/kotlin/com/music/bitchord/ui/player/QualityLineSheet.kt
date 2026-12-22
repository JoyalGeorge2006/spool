package com.music.bitchord.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.chrisbanes.haze.HazeState
import com.music.bitchord.ui.components.continuous

/**
 * What the player's meta line opens: where the track is playing from, and the
 * ceiling for this session.
 *
 * The list is deliberately flat and small. Auto is the first entry and means
 * "follow Settings", so its subtitle says what Auto is doing right now rather
 * than the word Auto alone — the same rule the settings rows follow. The four
 * rungs below it set a ceiling for this session only; they never rewrite the
 * listener's Wi-Fi or mobile-data choice, which is why Auto has to exist at all.
 *
 * Nothing here is a new colour, a card or a badge: rows on the sheet's own
 * surface, the current one marked with a tick, as every other player sheet does.
 */
@Composable
internal fun QualityLineSheet(
    hazeState: HazeState,
    originText: String,
    onOpenOrigin: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val chosen by PlayerPlatform.host.sessionQuality.collectAsStateWithLifecycle()
    val live by PlayerPlatform.host.liveQuality.collectAsStateWithLifecycle()

    PlayerDrawer(
        hazeState = hazeState,
        title = "Quality",
        onDismiss = onDismiss,
        containerColor = scheme.surfaceContainerLow,
        contentColor = scheme.onSurface,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // The old destination, kept as the first row: this sheet replaces a
            // tap that used to go straight there, so it stays one tap away.
            SheetRow(
                title = originText,
                subtitle = null,
                ticked = false,
                onClick = {
                    onDismiss()
                    onOpenOrigin()
                },
            )
            Text(
                text = "Ceiling for this session",
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 14.dp, top = 10.dp, bottom = 2.dp),
            )
            SheetRow(
                title = "Auto",
                subtitle = "Follows Settings" +
                    live.label.takeIf { it.isNotEmpty() }?.let { " · $it" }.orEmpty(),
                ticked = chosen == null,
                onClick = {
                    PlayerPlatform.host.setSessionQuality(null)
                    onDismiss()
                },
            )
            listOf(
                SessionQuality.LOW,
                SessionQuality.MEDIUM,
                SessionQuality.HIGH,
                SessionQuality.LOSSLESS,
            ).forEach { rung ->
                SheetRow(
                    title = rung.title,
                    subtitle = rung.detail,
                    ticked = chosen == rung,
                    onClick = {
                        PlayerPlatform.host.setSessionQuality(rung)
                        onDismiss()
                    },
                )
            }
        }
    }
}

private val SessionQuality.title: String
    get() = when (this) {
        SessionQuality.AUTO -> "Auto"
        SessionQuality.LOW -> "Low"
        SessionQuality.MEDIUM -> "Medium"
        SessionQuality.HIGH -> "High"
        SessionQuality.LOSSLESS -> "Lossless"
    }

private val SessionQuality.detail: String
    get() = when (this) {
        SessionQuality.AUTO -> "Follows Settings"
        SessionQuality.LOW -> "~64 kbps · smallest download"
        SessionQuality.MEDIUM -> "Best available · ~171 kbps Opus"
        SessionQuality.HIGH -> "Up to 320 kbps where a source has it"
        SessionQuality.LOSSLESS -> "Bit-exact where a source has it"
    }

@Composable
private fun SheetRow(
    title: String,
    subtitle: String?,
    ticked: Boolean,
    onClick: () -> Unit,
) {
    val ink = MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp).continuous())
            .background(ink.copy(alpha = 0.05f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, color = ink, maxLines = 1)
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                )
            }
        }
        if (ticked) {
            Text(
                text = "\u2713",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}
