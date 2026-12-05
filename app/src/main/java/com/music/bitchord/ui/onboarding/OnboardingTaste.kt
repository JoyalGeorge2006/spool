package com.music.bitchord.ui.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.music.bitchord.R
import com.music.bitchord.data.MusicRegion
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.ArtistRef
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.settings.AppSettings
import kotlinx.coroutines.withTimeoutOrNull

/** Onboarding page 2: which languages the listener plays. Same setting as Settings. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColumnScope.LanguagePage(
    onBack: () -> Unit,
    onNext: () -> Unit,
    onSkip: () -> Unit,
) {
    val region by AppSettings.musicRegion.collectAsState()
    val active = MusicRegion.activeLanguages(region).map { it.id }.toSet()
    // Every language Spool knows, the phone country's own first.
    val home = MusicRegion.languagesFor(MusicRegion.countryOf(region))
    val offered = home + MusicRegion.languages.values.filter { l -> home.none { it.id == l.id } }

    Spacer(Modifier.height(16.dp))
    BackButton(onBack)
    Spacer(Modifier.height(20.dp))
    Title(stringResource(R.string.onboarding_languages_title))
    Spacer(Modifier.height(12.dp))
    Text(
        text = stringResource(R.string.onboarding_languages_body),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(24.dp))
    // The chips scroll in the space left over, so Next and Skip below keep
    // their full height instead of being squeezed off the bottom.
    FlowRow(
        modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        offered.forEach { language ->
            val on = language.id in active
            Box(
                Modifier
                    .clip(CircleShape)
                    .background(
                        if (on) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.secondaryContainer,
                    )
                    .clickable { AppSettings.pickMusicLanguage(language.id) }
                    .padding(horizontal = 18.dp, vertical = 11.dp),
            ) {
                Text(
                    text = language.label,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.W600,
                    color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onBackground,
                )
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    PillButton(label = stringResource(R.string.onboarding_next), onClick = onNext, primary = true)
    Spacer(Modifier.height(12.dp))
    PillButton(label = stringResource(R.string.onboarding_skip), onClick = onSkip, primary = false)
    Spacer(Modifier.height(16.dp))
}

/** An artist the picker found on YouTube Music: the id the taste seed needs, and a photo. */
private class FoundArtist(val ref: ArtistRef, val photo: String?)

private fun String.lettersOnly() = lowercase().filter { it.isLetterOrDigit() }

private suspend fun findArtist(name: String): FoundArtist? = withTimeoutOrNull(8_000L) {
    val key = name.lettersOnly()
    YtMusicRepository.search(name, SearchFilter.ARTISTS).getOrNull().orEmpty()
        .asSequence()
        .mapNotNull { (it as? SearchResult.Browse)?.item }
        .firstOrNull { item ->
            val title = item.title.lettersOnly()
            item.type == BrowseType.ARTIST && item.browseId.startsWith("UC") &&
                (title == key || title.contains(key) || key.contains(title))
        }
        ?.let { FoundArtist(ArtistRef(name = it.title, browseId = it.browseId), it.thumbnailUrl) }
}

/** Onboarding page 3: artists the listener likes, as taste seeds for the first Home. */
@Composable
internal fun ColumnScope.ArtistPage(
    onBack: () -> Unit,
    onDone: (List<ArtistRef>) -> Unit,
    onSkip: () -> Unit,
) {
    val region by AppSettings.musicRegion.collectAsState()
    val names = remember(region) {
        val ids = MusicRegion.activeLanguages(region).map { it.id }.ifEmpty { listOf("english") }
        val each = (STARTER_COUNT / ids.size).coerceAtLeast(6)
        ids.flatMap { OnboardingStarters.forLanguage(it).take(each) }.distinct().take(STARTER_COUNT)
            .ifEmpty { OnboardingStarters.forLanguage("english").take(STARTER_COUNT) }
    }
    val picked = remember { mutableStateListOf<ArtistRef>() }

    Spacer(Modifier.height(16.dp))
    BackButton(onBack)
    Spacer(Modifier.height(20.dp))
    Title(stringResource(R.string.onboarding_artists_title))
    Spacer(Modifier.height(12.dp))
    Text(
        text = stringResource(R.string.onboarding_artists_body),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(16.dp))
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.weight(1f).fillMaxWidth(),
    ) {
        items(names) { name ->
            val found by produceState<FoundArtist?>(initialValue = null, name) { value = findArtist(name) }
            ArtistTile(
                name = name,
                found = found,
                selected = found?.ref?.let { ref -> picked.any { it.browseId == ref.browseId } } == true,
                onClick = {
                    val ref = found?.ref ?: return@ArtistTile
                    val existing = picked.indexOfFirst { it.browseId == ref.browseId }
                    if (existing >= 0) picked.removeAt(existing) else picked.add(ref)
                },
            )
        }
    }
    Spacer(Modifier.height(12.dp))
    PillButton(
        label = stringResource(R.string.onboarding_next),
        onClick = { onDone(picked.toList()) },
        enabled = picked.size >= MIN_PICKS,
        primary = true,
    )
    Spacer(Modifier.height(12.dp))
    PillButton(label = stringResource(R.string.onboarding_skip), onClick = onSkip, primary = false)
    Spacer(Modifier.height(16.dp))
}

@Composable
private fun ArtistTile(name: String, found: FoundArtist?, selected: Boolean, onClick: () -> Unit) {
    val ink = MaterialTheme.colorScheme.onBackground
    Column(
        Modifier.fillMaxWidth().alpha(if (found == null) 0.55f else 1f).clickable(enabled = found != null, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(92.dp), contentAlignment = Alignment.Center) {
            val ring = if (selected) Modifier.border(3.dp, ink, CircleShape) else Modifier
            Box(
                Modifier.size(92.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant).then(ring),
                contentAlignment = Alignment.Center,
            ) {
                if (found?.photo != null) {
                    AsyncImage(
                        model = found.photo,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    // The neutral placeholder: initials on a flat tile, never a gradient.
                    Text(
                        text = name.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1).uppercase() },
                        fontSize = 26.sp,
                        fontWeight = FontWeight.W700,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (selected) {
                Box(
                    Modifier.align(Alignment.BottomEnd).size(26.dp).clip(CircleShape).background(ink),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("\u2713", color = MaterialTheme.colorScheme.background, fontSize = 15.sp, fontWeight = FontWeight.W800)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.W600,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            color = ink,
        )
    }
}

private const val MIN_PICKS = 3
private const val STARTER_COUNT = 24
