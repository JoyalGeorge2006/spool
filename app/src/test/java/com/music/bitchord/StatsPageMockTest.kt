package com.music.bitchord

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers.Pixel7
import com.github.takahirom.roborazzi.captureRoboImage
import com.music.bitchord.ui.icons.BitChordIcons
import com.music.bitchord.ui.theme.BitChordTheme
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Mocks for the listening-stats page — drawn, not built.
 *
 * Nothing here ships and nothing here is wired to anything: the page is a
 * picture of what it would look like, in the app's own theme, type and colours,
 * with a plausible week of listening behind it so the charts have shape.
 *
 * The numbers are a week of ordinary listening, chosen so every section has
 * something in it. The empty and one-song frames are the states a fresh install
 * actually lands on, drawn the same way, because the page has to be honest on
 * day one rather than look broken.
 *
 * The hour chart is drawn twice, as 24 thin bars and as a radial, so the choice
 * can be made by eye.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = Pixel7)
class StatsPageMockTest {

    @get:Rule val compose = createComposeRule()

    @Test fun populatedLight() = shot("stats_page_light", dark = false, fill = Fill.Populated, hour = HourChart.Bars, scroll = 0)

    @Test fun populatedLightBelow() = shot("stats_page_light_below", dark = false, fill = Fill.Populated, hour = HourChart.Bars, scroll = 1000)

    @Test fun populatedLightLists() = shot("stats_page_light_lists", dark = false, fill = Fill.Populated, hour = HourChart.Bars, scroll = 1700)

    @Test fun populatedDark() = shot("stats_page_dark", dark = true, fill = Fill.Populated, hour = HourChart.Bars, scroll = 0)

    @Test fun populatedDarkBelow() = shot("stats_page_dark_below", dark = true, fill = Fill.Populated, hour = HourChart.Bars, scroll = 1000)

    @Test fun hourRadialLight() = shot("stats_hour_radial_light", dark = false, fill = Fill.Populated, hour = HourChart.Radial, scroll = 1360)

    @Test fun emptyLight() = shot("stats_empty_light", dark = false, fill = Fill.Empty, hour = HourChart.Bars, scroll = 0)

    @Test fun oneSongLight() = shot("stats_one_song_light", dark = false, fill = Fill.OneSong, hour = HourChart.Bars, scroll = 0)

    @Test fun entryLight() = captureRoboImage("build/outputs/roborazzi/stats_entry_light.png") {
        BitChordTheme(darkTheme = false) { EntryMock() }
    }

    private fun shot(name: String, dark: Boolean, fill: Fill, hour: HourChart, scroll: Int) {
        captureRoboImage("build/outputs/roborazzi/$name.png") {
            BitChordTheme(darkTheme = dark) { StatsPageMock(dark, fill, hour, scroll) }
        }
    }

    private enum class Fill { Populated, Empty, OneSong }

    private enum class HourChart { Bars, Radial }

    // ── the page ────────────────────────────────────────────────────────────

    @Composable
    private fun StatsPageMock(dark: Boolean, fill: Fill, hour: HourChart, scroll: Int) {
        val scheme = MaterialTheme.colorScheme
        val populated = fill == Fill.Populated
        Column(
            Modifier
                .fillMaxSize()
                .background(scheme.background)
                .verticalScroll(rememberScrollState(initial = scroll))
                .padding(bottom = 28.dp),
        ) {
            PageTitle("Stats")
            RangeChips()
            if (fill == Fill.Empty) {
                EmptyCard()
                return@Column
            }
            HeroCard(fill)
            Spacer(Modifier.height(14.dp))
            FavouriteArtistCard(fill)
            Spacer(Modifier.height(14.dp))
            FavouriteSongCard(fill)
            Spacer(Modifier.height(26.dp))
            SectionTitle("Artist breakdown")
            Breakdown(fill)
            Spacer(Modifier.height(26.dp))
            SectionTitle("Listening by day")
            if (populated) {
                DayBars(peak = 2)
            } else {
                DayBars(peak = 1, values = listOf(0f, 0.9f, 0f, 0f, 0f, 0f, 0f))
            }
            Spacer(Modifier.height(26.dp))
            SectionTitle("Listening by hour")
            if (hour == HourChart.Radial) HourRadial(peak = if (populated) 13 else 21) else HourBars(fill)
            Spacer(Modifier.height(26.dp))
            SectionTitle("Top songs", trailing = { ShufflePill() })
            TopSongs(fill)
            Spacer(Modifier.height(22.dp))
            SectionTitle("Top artists")
            TopArtists(fill)
            Spacer(Modifier.height(18.dp))
            Footnote(fill)
        }
    }

    @Composable
    private fun PageTitle(text: String) {
        Row(
            Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = BitChordIcons.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(22.dp).rotate(180f),
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.displayLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
    }

    @Composable
    private fun RangeChips() {
        val scheme = MaterialTheme.colorScheme
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                listOf("1 week", "1 month", "3 months"),
                listOf("6 months", "1 year", "All time"),
            ).forEachIndexed { rowIndex, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEachIndexed { columnIndex, label ->
                        val selected = rowIndex == 0 && columnIndex == 0
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(50))
                                .background(if (selected) scheme.onBackground else scheme.surfaceContainerLow)
                                .padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) scheme.background else scheme.onSurface,
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun HeroCard(fill: Fill) {
        val scheme = MaterialTheme.colorScheme
        val total = when (fill) {
            Fill.Populated -> "3h 42m"
            else -> "0h 4m"
        }
        val sub = when (fill) {
            Fill.Populated -> "1 week · 41 plays"
            else -> "1 week · 1 play"
        }
        val tiles = when (fill) {
            Fill.Populated -> listOf("41" to "Plays", "28" to "Songs", "19" to "Artists", "12" to "Albums")
            else -> listOf("1" to "Plays", "1" to "Songs", "1" to "Artists", "0" to "Albums")
        }
        Column(
            Modifier
                .padding(horizontal = 16.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(scheme.surfaceContainerLow)
                .padding(20.dp),
        ) {
            Text(
                text = "Time listened",
                style = MaterialTheme.typography.labelLarge,
                color = scheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = total,
                style = MaterialTheme.typography.displayMedium.copy(fontSize = 44.sp, lineHeight = 48.sp),
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface,
            )
            Text(
                text = sub,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth()) {
                tiles.forEachIndexed { index, (value, label) ->
                    if (index > 0) {
                        Box(
                            Modifier
                                .width(1.dp)
                                .height(30.dp)
                                .background(scheme.outlineVariant),
                        )
                    }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = value,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = scheme.onSurface,
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun FavouriteArtistCard(fill: Fill) {
        val scheme = MaterialTheme.colorScheme
        Row(
            Modifier
                .padding(horizontal = 16.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(scheme.surfaceContainerLow)
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Cover(size = 56, circle = true)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Favourite artist",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                )
                Text(
                    text = "Sonu Nigam",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (fill == Fill.Populated) "42 min · 12 plays" else "3 min · 1 play",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }

    @Composable
    private fun FavouriteSongCard(fill: Fill) {
        val scheme = MaterialTheme.colorScheme
        Row(
            Modifier
                .padding(horizontal = 16.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(scheme.surfaceContainerLow)
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Cover(size = 56)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Favourite song",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                )
                Text(
                    text = "Akhiyon Se Goli Maare",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "Jaspinder Narula, Sonu Nigam · 4:12",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(scheme.onBackground),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = BitChordIcons.Play,
                    contentDescription = null,
                    tint = scheme.background,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }

    @Composable
    private fun Breakdown(fill: Fill) {
        val scheme = MaterialTheme.colorScheme
        val rows = when (fill) {
            Fill.Populated -> listOf(
                "Sonu Nigam" to 0.38f,
                "Arijit Singh" to 0.22f,
                "Jaspinder Narula" to 0.14f,
                "Shreya Ghoshal" to 0.09f,
                "Pritam" to 0.06f,
            )
            else -> listOf("Sonu Nigam" to 1f)
        }
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            rows.forEach { (name, share) ->
                Column {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = name,
                            style = MaterialTheme.typography.bodyLarge,
                            color = scheme.onSurface,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${(share * 100).toInt()}%",
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(scheme.surfaceContainerHighest)) {
                        Box(
                            Modifier
                                .fillMaxWidth(share)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(3.dp))
                                .background(scheme.onBackground),
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun DayBars(peak: Int, values: List<Float> = listOf(0.35f, 0.62f, 1f, 0.48f, 0.7f, 0.26f, 0.44f)) {
        val scheme = MaterialTheme.colorScheme
        val days = listOf("S", "M", "T", "W", "T", "F", "S")
        Column(Modifier.padding(horizontal = 16.dp)) {
            Row(
                Modifier.fillMaxWidth().height(120.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                values.forEachIndexed { index, value ->
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight(value.coerceAtLeast(0.04f))
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (index == peak) scheme.onBackground else scheme.surfaceContainerHighest),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                days.forEachIndexed { index, day ->
                    Text(
                        text = day,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (index == peak) scheme.onSurface else scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = if (peak == 2) "Most active: Tuesday" else "Most active: Monday",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
    }

    @Composable
    private fun HourBars(fill: Fill) {
        val scheme = MaterialTheme.colorScheme
        val peak = if (fill == Fill.Populated) 13 else 21
        val values = if (fill == Fill.Populated) {
            listOf(
                0.05f, 0.03f, 0.02f, 0.02f, 0.03f, 0.12f, 0.22f, 0.34f,
                0.28f, 0.2f, 0.18f, 0.26f, 0.4f, 1f, 0.72f, 0.5f,
                0.42f, 0.38f, 0.44f, 0.52f, 0.66f, 0.58f, 0.3f, 0.12f,
            )
        } else {
            List(24) { index -> if (index == 21) 1f else 0f }
        }
        Column(Modifier.padding(horizontal = 16.dp)) {
            Row(
                Modifier.fillMaxWidth().height(96.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                values.forEachIndexed { index, value ->
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight(value.coerceAtLeast(0.03f))
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (index == peak) scheme.onBackground else scheme.surfaceContainerHighest),
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth()) {
                listOf("12am", "6am", "12pm", "6pm").forEach { label ->
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = if (fill == Fill.Populated) "Most active: 1 pm" else "Most active: 9 pm",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
    }

    @Composable
    private fun HourRadial(peak: Int) {
        val scheme = MaterialTheme.colorScheme
        val values = listOf(
            0.05f, 0.03f, 0.02f, 0.02f, 0.03f, 0.12f, 0.22f, 0.34f,
            0.28f, 0.2f, 0.18f, 0.26f, 0.4f, 1f, 0.72f, 0.5f,
            0.42f, 0.38f, 0.44f, 0.52f, 0.66f, 0.58f, 0.3f, 0.12f,
        )
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.size(230.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val centre = Offset(size.width / 2f, size.height / 2f)
                    val inner = size.minDimension * 0.30f
                    val span = size.minDimension * 0.19f
                    val width = (2 * Math.PI * inner / values.size * 0.55).toFloat()
                    values.forEachIndexed { index, value ->
                        val angle = (-90f + index * (360f / values.size)) * Math.PI / 180.0
                        val outer = inner + span * value.coerceAtLeast(0.08f)
                        val start = Offset(
                            (centre.x + inner * Math.cos(angle)).toFloat(),
                            (centre.y + inner * Math.sin(angle)).toFloat(),
                        )
                        val end = Offset(
                            (centre.x + outer * Math.cos(angle)).toFloat(),
                            (centre.y + outer * Math.sin(angle)).toFloat(),
                        )
                        drawLine(
                            color = if (index == peak) {
                                androidx.compose.ui.graphics.Color(0xFF121212)
                            } else {
                                androidx.compose.ui.graphics.Color(0xFFD9D9D9)
                            },
                            start = start,
                            end = end,
                            strokeWidth = width,
                            cap = androidx.compose.ui.graphics.StrokeCap.Round,
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "1 pm",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface,
                    )
                    Text(
                        text = "Most active",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Most active: 1 pm",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
    }

    @Composable
    private fun ShufflePill() {
        val scheme = MaterialTheme.colorScheme
        Row(
            Modifier
                .clip(RoundedCornerShape(50))
                .background(scheme.onBackground)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = BitChordIcons.Shuffle,
                contentDescription = null,
                tint = scheme.background,
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "Shuffle",
                style = MaterialTheme.typography.labelLarge,
                color = scheme.background,
            )
        }
    }

    @Composable
    private fun TopSongs(fill: Fill) {
        val rows = if (fill == Fill.Populated) {
            listOf(
                Triple("Akhiyon Se Goli Maare", "Jaspinder Narula, Sonu Nigam", "6 plays"),
                Triple("Kesariya", "Arijit Singh", "4 plays"),
                Triple("Tum Hi Ho", "Arijit Singh", "4 plays"),
                Triple("Kal Ho Naa Ho", "Sonu Nigam", "3 plays"),
                Triple("Channa Mereya", "Arijit Singh", "3 plays"),
            )
        } else {
            listOf(Triple("Akhiyon Se Goli Maare", "Jaspinder Narula, Sonu Nigam", "1 play"))
        }
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            rows.forEachIndexed { index, (title, artist, plays) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "${index + 1}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(20.dp),
                    )
                    Cover(size = 44)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = plays,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    @Composable
    private fun TopArtists(fill: Fill) {
        val rows = if (fill == Fill.Populated) {
            listOf("Sonu Nigam" to "42 min", "Arijit Singh" to "24 min", "Jaspinder Narula" to "15 min")
        } else {
            listOf("Sonu Nigam" to "3 min")
        }
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            rows.forEachIndexed { index, (name, time) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "${index + 1}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(20.dp),
                    )
                    Box(
                        Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    listOf(Color(0xFF6E8BB5), Color(0xFF3D5A80), Color(0xFF243B53)),
                                ),
                            ),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = name,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = time,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    @Composable
    private fun Footnote(fill: Fill) {
        Text(
            text = if (fill == Fill.OneSong) {
                "Counted on this phone, inside Spool only. One play is one play — the page fills in as you listen."
            } else {
                "Counted on this phone, inside Spool only. Plays in other apps and on other devices are not included."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }

    @Composable
    private fun EmptyCard() {
        val scheme = MaterialTheme.colorScheme
        Column(
            Modifier
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(scheme.surfaceContainerLow)
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(8.dp))
            Icon(
                imageVector = BitChordIcons.MusicNote,
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(34.dp),
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = "Nothing counted yet",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Spool counts what plays here, on this phone. Play a song and this page starts filling in.",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(18.dp))
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(scheme.onBackground)
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            ) {
                Text(
                    text = "Open Home",
                    style = MaterialTheme.typography.labelLarge,
                    color = scheme.background,
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    /** A stand-in for artwork: the real page draws the track's own cover. */
    @Composable
    private fun Cover(size: Int, circle: Boolean = false) {
        Box(
            Modifier
                .size(size.dp)
                .clip(if (circle) CircleShape else RoundedCornerShape(10.dp))
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFFE45A6E), Color(0xFFFFA45C), Color(0xFF7A3CC2)),
                    ),
                ),
        )
    }

    @Composable
    private fun SectionTitle(text: String, trailing: (@Composable () -> Unit)? = null) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            trailing?.invoke()
        }
    }

    // ── where it opens from ─────────────────────────────────────────────────

    /** The Replay page's top, with the Stats row the page would carry. */
    @Composable
    private fun EntryMock() {
        val scheme = MaterialTheme.colorScheme
        Column(Modifier.fillMaxSize().background(scheme.background).padding(top = 14.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = BitChordIcons.ChevronRight,
                    contentDescription = null,
                    tint = scheme.onBackground,
                    modifier = Modifier.size(22.dp).rotate(180f),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "Replay",
                    style = MaterialTheme.typography.displayLarge,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onBackground,
                )
            }
            Text(
                text = "Your listening, week by week and year by year.",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
            Spacer(Modifier.height(18.dp))
            ActionRow(BitChordIcons.Clock, "Stats", highlighted = true)
            Spacer(Modifier.height(10.dp))
            ActionRow(BitChordIcons.Play, "Open Replay", highlighted = false)
            Spacer(Modifier.height(10.dp))
            ActionRow(BitChordIcons.Shuffle, "Share Replay", highlighted = false)
            Spacer(Modifier.height(22.dp))
            Text(
                text = "The Stats row is the new part. It sits with the page's other two actions, so it is one tap from Replay and one from Library.",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }
    }

    @Composable
    private fun ActionRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, highlighted: Boolean) {
        val scheme = MaterialTheme.colorScheme
        Row(
            Modifier
                .padding(horizontal = 20.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(if (highlighted) scheme.surfaceContainerHighest else scheme.surfaceContainerLow)
                .padding(horizontal = 16.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = scheme.onSurface,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = BitChordIcons.ChevronRight,
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}
