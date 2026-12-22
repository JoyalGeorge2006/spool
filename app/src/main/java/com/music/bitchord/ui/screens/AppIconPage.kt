package com.music.bitchord.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.AppIconChoice
import com.music.bitchord.R
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.icons.BitChordIcons

/**
 * The App icon page: every launcher icon the app ships, and which one is on.
 *
 * The icon is drawn by the launcher, not by the app, so the page promises only
 * what the app can keep: the entry it enables changes at once, and the picture
 * on the home screen changes when the launcher next draws it. That is said once,
 * under the grid, rather than in a toast that disappears before it is read.
 *
 * No search and no sort: fourteen icons fit in a couple of screens, and a sort
 * over a fixed set has nothing to sort by that the eye cannot see.
 */
@Composable
fun AppIconPage(
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val selected by AppSettings.appIcon.collectAsStateWithLifecycle()
    Column(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(bottom = 26.dp),
    ) {
        SettingsPageTitle(stringResource(R.string.app_icon))
        CurrentIcon(selected)
        Spacer(Modifier.height(18.dp))
        IconGrid(selected) { AppSettings.setAppIcon(it) }
        Spacer(Modifier.height(20.dp))
        LauncherNote()
    }
}

/** The icon in use: large, named, and marked as current. */
@Composable
private fun CurrentIcon(icon: AppIconChoice) {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier
            .padding(horizontal = 20.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(scheme.surfaceContainerLow)
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            painter = painterResource(icon.preview),
            contentDescription = null,
            modifier = Modifier.size(96.dp).clip(RoundedCornerShape(26.dp)),
        )
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(icon.label),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
            )
            Spacer(Modifier.width(10.dp))
            Row(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(scheme.onBackground)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = BitChordIcons.Check,
                    contentDescription = null,
                    tint = scheme.background,
                    modifier = Modifier.size(12.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.app_icon_in_use),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.background,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(icon.style),
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
        )
    }
}

/** Every icon, three across, the one in use ringed and ticked. */
@Composable
private fun IconGrid(selected: AppIconChoice, onSelect: (AppIconChoice) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier.padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        AppIconChoice.entries.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                row.forEach { option ->
                    val on = option == selected
                    Column(
                        Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(contentAlignment = Alignment.BottomEnd) {
                            val shape = RoundedCornerShape(22.dp)
                            val ring = if (on) {
                                Modifier.border(2.dp, scheme.onBackground, shape)
                            } else {
                                Modifier
                            }
                            Image(
                                painter = painterResource(option.preview),
                                contentDescription = stringResource(option.label),
                                modifier = Modifier
                                    .size(78.dp)
                                    .clip(shape)
                                    .then(ring)
                                    .clickable { onSelect(option) },
                            )
                            if (on) {
                                Box(
                                    Modifier
                                        .size(20.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(scheme.onBackground),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = BitChordIcons.Check,
                                        contentDescription = null,
                                        tint = scheme.background,
                                        modifier = Modifier.size(12.dp),
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = stringResource(option.label),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (on) scheme.onSurface else scheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                        )
                    }
                }
                // A short last row keeps its cells the same width as the rest.
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** What the page can and cannot promise, said once, where the change happens. */
@Composable
private fun LauncherNote() {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier
            .padding(horizontal = 20.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(scheme.surfaceContainerLow)
            .padding(16.dp),
    ) {
        Text(
            text = stringResource(R.string.app_icon_note_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = scheme.onSurface,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.app_icon_note),
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
            color = scheme.onSurfaceVariant,
        )
    }
}
