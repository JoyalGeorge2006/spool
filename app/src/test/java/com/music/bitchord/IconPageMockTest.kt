package com.music.bitchord

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers.Pixel7
import com.github.takahirom.roborazzi.captureRoboImage
import com.music.bitchord.ui.icons.BitChordIcons
import com.music.bitchord.ui.screens.SettingsPageTitle
import com.music.bitchord.ui.screens.SpoolSettingsSurface
import com.music.bitchord.ui.theme.BitChordTheme
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The App icon page, drawn around the twelve icons he approved — drawn, not built.
 *
 * Nothing here ships. The page is a picture of what it would look like inside
 * Settings, in the app's own surface, with the twelve icons as real bitmaps so
 * the grid is judged on the icons rather than on placeholders.
 *
 * Two things are settled in the drawing rather than asked:
 *
 * - No search and no sort. Twelve icons fit on one screen and a half; a search
 *   field over twelve rows is furniture, and a sort over a fixed set has nothing
 *   to sort by that the eye cannot see. They come back if the set ever grows past
 *   a screenful.
 * - What the page promises about the launcher. Changing an icon on Android means
 *   switching which activity-alias the launcher sees, and the launcher is what
 *   decides when to redraw: the new icon lands when it refreshes, and a shortcut
 *   already pinned to the home screen can be left pointing at the old one until
 *   it is re-added. So the page says that, once, where the change happens,
 *   instead of promising something the app cannot keep.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = Pixel7)
class IconPageMockTest {

    @get:Rule val compose = createComposeRule()

    private data class IconOption(val slug: String, val label: String, val style: String)

    private val icons = listOf(
        IconOption("01_default", "Default", "Cream and ink"),
        IconOption("02_pixel", "Pixel", "26px grid"),
        IconOption("03_neon", "Neon", "Lit from inside"),
        IconOption("04_retro", "Retro", "Banded sunset"),
        IconOption("05_handdrawn", "Hand-drawn", "Paper and ink"),
        IconOption("06_photo", "Photo", "Lens gradient"),
        IconOption("07_cute_pink", "Cute pink", "Pastel and sparkles"),
        IconOption("08_cute_mint", "Cute mint", "Mint to lavender"),
        IconOption("09_dark", "Dark", "For dark wallpapers"),
        IconOption("10_light", "Light", "White and ink"),
        IconOption("11_mesh", "Mesh", "Vivid gradient"),
        IconOption("12_glass", "Frost", "The app's own material"),
    )

    @Test fun iconPageLight() = shot("icon_page_light", dark = false)

    @Test fun iconPageDark() = shot("icon_page_dark", dark = true)

    private fun shot(name: String, dark: Boolean) {
        captureRoboImage("build/outputs/roborazzi/$name.png") {
            BitChordTheme(darkTheme = dark) {
                SpoolSettingsSurface {
                    IconPage(dark = dark, selected = 0)
                }
            }
        }
    }

    private fun bitmap(slug: String): ImageBitmap? = runCatching {
        javaClass.classLoader!!.getResourceAsStream("spool_icons/spool_icon_${slug}_512.png")
            ?.let { BitmapFactory.decodeStream(it)?.asImageBitmap() }
    }.getOrNull()

    @Composable
    private fun IconPage(dark: Boolean, selected: Int) {
        Column(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 26.dp),
        ) {
            SettingsPageTitle("App icon")
            Hero(icons[selected])
            Spacer(Modifier.height(18.dp))
            Grid(icons, selected)
            Spacer(Modifier.height(20.dp))
            LauncherNote()
        }
    }

    /** The icon in use: big, named, and marked as current. */
    @Composable
    private fun Hero(icon: IconOption) {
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
            val art = bitmap(icon.slug)
            if (art != null) {
                Image(
                    bitmap = art,
                    contentDescription = null,
                    modifier = Modifier.size(96.dp).clip(RoundedCornerShape(26.dp)),
                )
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = icon.label,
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
                        text = "In use",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.background,
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = icon.style,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
    }

    /** Twelve icons, three across, the one in use ringed and ticked. */
    @Composable
    private fun Grid(options: List<IconOption>, selected: Int) {
        val scheme = MaterialTheme.colorScheme
        Column(
            Modifier.padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            options.chunked(3).forEachIndexed { rowIndex, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    row.forEachIndexed { columnIndex, option ->
                        val index = rowIndex * 3 + columnIndex
                        Column(
                            Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(contentAlignment = Alignment.BottomEnd) {
                                val art = bitmap(option.slug)
                                val shape = RoundedCornerShape(22.dp)
                                val ring = if (index == selected) {
                                    Modifier.border(2.dp, scheme.onBackground, shape)
                                } else {
                                    Modifier
                                }
                                if (art != null) {
                                    Image(
                                        bitmap = art,
                                        contentDescription = null,
                                        modifier = Modifier
                                            .size(78.dp)
                                            .clip(shape)
                                            .then(ring),
                                    )
                                }
                                if (index == selected) {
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
                                text = option.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (index == selected) scheme.onSurface else scheme.onSurfaceVariant,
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
                text = "How the change lands",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Your launcher draws the icon, so it appears when the launcher next refreshes - usually within a moment, sometimes not until it restarts. A shortcut already on your home screen can keep the old icon until you add it again. Nothing inside the app changes.",
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                color = scheme.onSurfaceVariant,
            )
        }
    }
}
