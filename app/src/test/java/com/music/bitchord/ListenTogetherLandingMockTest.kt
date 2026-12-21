package com.music.bitchord

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Person
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.platform.testTag
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers.Pixel7
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import com.music.bitchord.ui.screens.LandingAvatar
import com.music.bitchord.ui.screens.PartyInkButton
import com.music.bitchord.ui.screens.PartyOutlineButton
import com.music.bitchord.ui.screens.SettingsPageTitle
import com.music.bitchord.ui.theme.BitChordTheme
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Landing mocks for the avatar treatment and the title size - drawn, not built.
 *
 * The layout below is a copy of PartyLanding and LandingHowItWorks as they are
 * in the app today, so the two buttons, the copy and the How it works block are
 * the real ones; the only thing each variant changes is the avatar treatment
 * (A, B) or the title size (C). Nothing here ships.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = Pixel7)
class ListenTogetherLandingMockTest {

    @get:Rule val compose = createComposeRule()

    private fun str(id: Int): String =
        ApplicationProvider.getApplicationContext<Context>().getString(id)

    private enum class Variant { A_HALO, B_RING, C_TITLE }

    @Composable
    private fun Avatar(variant: Variant) {
        when (variant) {
            Variant.A_HALO -> Box(contentAlignment = Alignment.Center) {
                // One neutral colour, static: a wash that reads as light behind
                // the picture and nothing else.
                Box(
                    Modifier
                        .size(200.dp)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f),
                                    Color.Transparent,
                                ),
                            ),
                        ),
                )
                LandingAvatar(url = null)
            }

            Variant.B_RING -> Box(
                modifier = Modifier
                    .size(96.dp)
                    .clip(CircleShape)
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f),
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                LandingAvatar(url = null)
            }

            Variant.C_TITLE -> LandingAvatar(url = null)
        }
    }

    @Composable
    private fun Landing(variant: Variant) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .verticalScroll(rememberScrollState())
                .testTag("landing-mock"),
        ) {
            SettingsPageTitle(str(R.string.listen_together))
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(36.dp))
                Avatar(variant)
                Spacer(Modifier.height(18.dp))
                Text(
                    text = str(R.string.listen_together_landing_title),
                    style = if (variant == Variant.C_TITLE) {
                        MaterialTheme.typography.headlineMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 30.sp,
                        )
                    } else {
                        MaterialTheme.typography.headlineSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.2).sp,
                        )
                    },
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = str(R.string.listen_together_landing_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(26.dp))
                PartyInkButton(
                    label = str(R.string.listen_together_create_action),
                    enabled = true,
                    onClick = {},
                )
                Spacer(Modifier.height(10.dp))
                PartyOutlineButton(
                    label = str(R.string.listen_together_join_existing),
                    enabled = true,
                    onClick = {},
                )
                Spacer(Modifier.height(30.dp))
            }
            HowItWorks()
        }
    }

    /** The app's own three rows, unchanged. */
    @Composable
    private fun HowItWorks() {
        Text(
            text = str(R.string.listen_together_how_it_works),
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.1).sp,
            ),
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
        )
        HowRow(
            title = str(R.string.listen_together_how_queue),
            subtitle = str(R.string.listen_together_how_queue_sub),
            icon = Icons.Rounded.Link,
        )
        HowRow(
            title = str(R.string.listen_together_how_add),
            subtitle = str(R.string.listen_together_how_add_sub),
            icon = Icons.Rounded.Person,
        )
        HowRow(
            title = str(R.string.listen_together_how_code),
            subtitle = str(R.string.listen_together_how_code_sub),
            icon = Icons.Rounded.Link,
        )
    }

    @Composable
    private fun HowRow(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
        androidx.compose.foundation.layout.Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            androidx.compose.material3.Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    private fun shot(variant: Variant, dark: Boolean) {
        compose.setContent {
            BitChordTheme(darkTheme = dark) { Landing(variant) }
        }
        compose.waitForIdle()
        val name = when (variant) {
            Variant.A_HALO -> "a"
            Variant.B_RING -> "b"
            Variant.C_TITLE -> "c"
        }
        compose.onRoot().captureRoboImage(
            "build/outputs/roborazzi/landing_${name}_${if (dark) "dark" else "light"}.png",
            roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
        )
    }

    @Test fun a_halo_light() = shot(Variant.A_HALO, false)
    @Test fun a_halo_dark() = shot(Variant.A_HALO, true)
    @Test fun b_ring_light() = shot(Variant.B_RING, false)
    @Test fun b_ring_dark() = shot(Variant.B_RING, true)
    @Test fun c_title_light() = shot(Variant.C_TITLE, false)
    @Test fun c_title_dark() = shot(Variant.C_TITLE, true)
}
