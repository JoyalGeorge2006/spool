package com.music.bitchord.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Gutter = 12.dp
private val PanelShape = RoundedCornerShape(12.dp)

/**
 * Settings > DJ. Same shapes as the rest of Spool's settings: one flat panel per group, no dividers,
 * rows 60 high, a value under its label, and the selected option carrying the row tint rather than
 * a colour of its own.
 *
 * "Music while it speaks" is a static line, not a switch: Spool has no ducking, and the honest
 * sentence is what the code actually does.
 */
@Composable
fun DjSettingsPage(
    speaks: Int,
    onSpeaks: (Int) -> Unit,
    voiceLabel: String,
    onVoice: () -> Unit,
    whatItSays: String,
    speedLabel: String,
    onSpeed: () -> Unit,
    setSize: Int,
    onSetSize: (Int) -> Unit,
    onMemory: () -> Unit,
    /** The session's own debug line: pool size, theme, and the set it is on. */
    debugLine: String = "",
    /** Why each song of the current set is in it, in order. */
    why: List<String> = emptyList(),
    modifier: Modifier = Modifier,
) {
    LazyColumn(modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 96.dp)) {
        item {
            Column(Modifier.padding(start = Gutter, end = Gutter, top = 12.dp)) {
                Text(
                    "DJ",
                    style = MaterialTheme.typography.headlineLarge.copy(fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.W700, letterSpacing = (-0.4).sp),
                )
                Text(
                    "Sets the DJ makes from your own music.",
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }

        item { GroupTitle("Voice") }
        item {
            Column(
                Modifier.padding(horizontal = Gutter).fillMaxWidth().clip(PanelShape).background(MaterialTheme.colorScheme.surface),
            ) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Speak between songs",
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.W600),
                        modifier = Modifier.weight(1f),
                    )
                    Switch(checked = speaks != 2, onCheckedChange = { on -> onSpeaks(if (on) 1 else 2) })
                }
                SettingRow("Voice", voiceLabel, onVoice)
                SettingRow("What it says", whatItSays, null)
                SettingRow("Speed", speedLabel, onSpeed)
            }
        }

        item { GroupTitle("How often it speaks") }
        item {
            Column(
                Modifier.padding(horizontal = Gutter).fillMaxWidth().clip(PanelShape).background(MaterialTheme.colorScheme.surface),
            ) {
                ChoiceRow("Every set", speaks == 0) { onSpeaks(0) }
                ChoiceRow("Every other set", speaks == 1) { onSpeaks(1) }
                ChoiceRow("Silent", speaks == 2) { onSpeaks(2) }
            }
        }

        item { GroupTitle("Music while it speaks") }
        item {
            Row(
                Modifier
                    .padding(horizontal = Gutter)
                    .fillMaxWidth()
                    .heightIn(min = 60.dp)
                    .clip(PanelShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "The music pauses for the voice.",
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item { GroupTitle("Sets") }
        item {
            Column(
                Modifier.padding(horizontal = Gutter).fillMaxWidth().clip(PanelShape).background(MaterialTheme.colorScheme.surface).padding(12.dp),
            ) {
                Text(
                    "Songs in a set",
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.W600),
                )
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(12, 20, 30).forEach { n ->
                        val selected = setSize == n
                        Box(
                            Modifier
                                .weight(1f)
                                .height(44.dp)
                                .clip(PanelShape)
                                .background(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh)
                                .clickable { onSetSize(n) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                n.toString(),
                                style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.W600),
                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }

        item { GroupTitle("Memory") }
        item {
            Column(
                Modifier.padding(horizontal = Gutter).fillMaxWidth().clip(PanelShape).background(MaterialTheme.colorScheme.surface),
            ) {
                SettingRow("What the DJ remembers", "Artists, plays and skips", onMemory)
            }
        }

        // A debug line nobody can see is not a debug line: this is where a strange pick gets explained.
        if (debugLine.isNotBlank()) {
            item { GroupTitle("This session") }
            item {
                Column(
                    Modifier
                        .padding(horizontal = Gutter)
                        .fillMaxWidth()
                        .clip(PanelShape)
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(12.dp),
                ) {
                    Text(
                        debugLine,
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    why.take(12).forEach { reason ->
                        Text(
                            reason,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
        }

        // Attribution, where a listener can find it. The full text is in NOTICE at the repository root.
        item {
            Text(
                "DJ engine based on Auden, GPL-3.0. Spoken lines use the phone's own voice.",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = Gutter + 2.dp, end = Gutter, top = 24.dp),
            )
        }
    }
}

@Composable
private fun GroupTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.W600),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = Gutter + 2.dp, top = 24.dp, bottom = 8.dp),
    )
}

@Composable
private fun SettingRow(label: String, value: String, onClick: (() -> Unit)?) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                label,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.W600),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onClick != null) {
            Spacer(Modifier.width(12.dp))
            Box(Modifier.width(20.dp).height(20.dp), contentAlignment = Alignment.Center) {
                Text("›", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ChoiceRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f) else MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.W600),
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Text("✓", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}
