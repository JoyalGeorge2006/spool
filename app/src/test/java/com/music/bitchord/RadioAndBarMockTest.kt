package com.music.bitchord

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers.Pixel7
import com.music.bitchord.ui.components.BitChordIcons
import com.music.bitchord.ui.components.BottomTab
import com.music.bitchord.ui.components.FloatingBottomBar
import com.music.bitchord.ui.screens.PartyInkButton
import com.music.bitchord.ui.screens.PartyOutlineButton
import com.music.bitchord.ui.screens.SettingsPageTitle
import com.music.bitchord.ui.theme.BitChordTheme
import dev.chrisbanes.haze.HazeState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Radio page and five-tab bar mocks - drawn, not built.
 *
 * Everything below is the app's own type, colour and components wherever they
 * exist (SettingsPageTitle, the ink and outline buttons, the real
 * FloatingBottomBar with five tabs). Cover art is a flat placeholder because a
 * headless render cannot load it; nothing else is invented.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = Pixel7)
class RadioAndBarMockTest {

    @get:Rule val compose = createComposeRule()

    private fun str(id: Int): String =
        ApplicationProvider.getApplicationContext<Context>().getString(id)

    private val stations = listOf(
        "Kester radio" to "from Ururi uruki theernnidam · Malayalam",
        "Malayalam evenings" to "from your Replay, November",
        "Focus" to "a mood station · English, Malayalam",
        "November, kept" to "from your top artists",
        "Sunday slow" to "from your history",
        "Tamil, kept" to "from your languages",
    )

    @Composable
    private fun Cover(letter: String, size: Int = 56, radius: Int = 10) {
        Box(
            modifier = Modifier
                .size(size.dp)
                .clip(RoundedCornerShape(radius.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = letter.take(1),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    @Composable
    private fun StationRow(name: String, seed: String, trailing: String? = null) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Cover(name)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = seed,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (trailing != null) {
                Text(
                    text = trailing,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    @Composable
    private fun SectionLabel(text: String) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 4.dp),
        )
    }

    /** R1: one station at a time, the tuner first. */
    @Composable
    private fun TunerFirst() {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).verticalScroll(rememberScrollState())) {
            SettingsPageTitle("Radio")
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier.size(168.dp).clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "K",
                        style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    "Kester radio",
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "from Ururi uruki theernnidam · Malayalam",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(18.dp))
                PartyInkButton(label = "Keep this station", enabled = true, onClick = {})
                Spacer(Modifier.height(10.dp))
                PartyOutlineButton(label = "Tune something else", enabled = true, onClick = {})
            }
            SectionLabel("Playing")
            StationRow("Ururi uruki theernnidam", "Kester · now", "0:42")
            SectionLabel("Next")
            StationRow("Puthan nilavil", "from this station", "3:51")
            StationRow("Mizhiyil", "because you played Kester twice", "4:12")
            StationRow("Ormakal", "a first play for you", "3:38")
            Spacer(Modifier.height(24.dp))
        }
    }

    /** R2: the stations you kept are the page; the live one is docked. */
    @Composable
    private fun KeptFirst() {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).verticalScroll(rememberScrollState())) {
            SettingsPageTitle("Radio")
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Cover("K", size = 44)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "Kester radio",
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        "playing · 0:42",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
            }
            SectionLabel("Kept")
            stations.forEach { (name, seed) -> StationRow(name, seed) }
            SectionLabel("From your Replay")
            StationRow("November's top artists", "a station per artist", "3")
            Spacer(Modifier.height(24.dp))
        }
    }

    /** R3: history first - what you tuned, when, and for how long. */
    @Composable
    private fun HistoryFirst() {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).verticalScroll(rememberScrollState())) {
            SettingsPageTitle("Radio")
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Radio, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.width(14.dp))
                Text(
                    "Tune a station",
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f),
                )
                Text("from a song, artist or mood", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            SectionLabel("Recent stations")
            StationRow("Kester radio", "today · 42 min", "resume")
            StationRow("Malayalam evenings", "yesterday · 1 h 12", "resume")
            StationRow("Focus", "Sunday · 38 min", "")
            StationRow("Tamil, kept", "Friday · 2 h 05", "")
            SectionLabel("Kept")
            stations.take(3).forEach { (name, seed) -> StationRow(name, seed) }
            Spacer(Modifier.height(24.dp))
        }
    }

    // ---- the bar ----

    private fun barTabs() = listOf(
        BottomTab("Listen", BitChordIcons.HomeOutline),
        BottomTab("Radio", Icons.Rounded.Radio),
        BottomTab("Explore", BitChordIcons.Explore),
        BottomTab("Library", BitChordIcons.Library),
        BottomTab("Search", BitChordIcons.Search),
    )

    @Composable
    private fun MiniPill() {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f), RoundedCornerShape(14.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Cover("U", size = 40, radius = 8)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Ururi uruki theernnidam", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
                Text("Kester", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            Icon(Icons.Rounded.SkipNext, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.width(12.dp))
            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(28.dp))
        }
    }

    /**
     * The real bar, with the labels arranged three ways. Version one is the
     * bar as it ships, five tabs; two and three are the label variants.
     */
    @Composable
    private fun BarMock(version: Int) {
        val haze = HazeState()
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp)) {
                MiniPill()
                Spacer(Modifier.height(10.dp))
                if (version == 1) {
                    FloatingBottomBar(
                        tabs = barTabs(),
                        selectedIndex = 0,
                        onTabSelected = {},
                        hazeState = haze,
                    )
                } else {
                    LabelBar(version)
                }
            }
        }
    }

    /** Versions two and three: the same pill, labels under the active tab only, then none. */
    @Composable
    private fun LabelBar(version: Int) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f), RoundedCornerShape(16.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            barTabs().forEachIndexed { index, tab ->
                val active = index == 0
                Column(
                    modifier = Modifier.weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (active) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f) else Color.Transparent)
                        .padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(tab.icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(22.dp))
                    if (version == 2 && active) {
                        Spacer(Modifier.height(3.dp))
                        Text(tab.label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
    }

    private fun shot(name: String, dark: Boolean, content: @Composable () -> Unit) {
        compose.setContent { BitChordTheme(darkTheme = dark) { content() } }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage(
            "build/outputs/roborazzi/$name.png",
            roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
        )
    }

    @Test fun radio_tuner_first_light() = shot("radio-tuner-first-light", false) { TunerFirst() }
    @Test fun radio_tuner_first_dark() = shot("radio-tuner-first-dark", true) { TunerFirst() }
    @Test fun radio_kept_first_light() = shot("radio-kept-first-light", false) { KeptFirst() }
    @Test fun radio_kept_first_dark() = shot("radio-kept-first-dark", true) { KeptFirst() }
    @Test fun radio_history_first_light() = shot("radio-history-first-light", false) { HistoryFirst() }
    @Test fun radio_history_first_dark() = shot("radio-history-first-dark", true) { HistoryFirst() }

    @Test fun bar_reference_light() = shot("bar-reference-light", false) { BarMock(1) }
    @Test fun bar_reference_dark() = shot("bar-reference-dark", true) { BarMock(1) }
    @Test fun bar_active_label_light() = shot("bar-active-label-light", false) { BarMock(2) }
    @Test fun bar_active_label_dark() = shot("bar-active-label-dark", true) { BarMock(2) }
    @Test fun bar_icons_only_light() = shot("bar-icons-only-light", false) { BarMock(3) }
    @Test fun bar_icons_only_dark() = shot("bar-icons-only-dark", true) { BarMock(3) }
}
