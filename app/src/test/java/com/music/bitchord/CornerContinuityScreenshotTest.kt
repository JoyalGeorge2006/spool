package com.music.bitchord

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.takahirom.roborazzi.captureRoboImage
import com.music.bitchord.ui.components.continuous
import com.music.bitchord.ui.theme.BitChordTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.GraphicsMode.Mode

/**
 * The corner, before and after: plain rounded corners, which are G1, beside the
 * G3 corner now used everywhere, at every radius the app draws.
 *
 * A render, not a test of pixels: the point is to look at it. Captured at a
 * device's density so the curves are drawn the way they are drawn on a phone.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class CornerContinuityScreenshotTest {

    @get:Rule
    val compose = createComposeRule()

    private val radii = listOf(8.dp, 12.dp, 16.dp, 20.dp, 24.dp)

    @Test
    fun corners_light() = shot(dark = false)

    @Test
    fun corners_dark() = shot(dark = true)

    private fun shot(dark: Boolean) {
        compose.setContent {
            BitChordTheme(darkTheme = dark) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text(
                        text = "plain rounded (G1)",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        radii.forEach { r -> Cell(r, g3 = false) }
                    }
                    Text(
                        text = "G3 continuous",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        radii.forEach { r -> Cell(r, g3 = true) }
                    }
                    // The same pair again, larger, so the shoulder is visible
                    // without a magnifying glass: 24 is the sheet corner.
                    Text(
                        text = "24, larger",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        BigCell(24.dp, g3 = false)
                        BigCell(24.dp, g3 = true)
                    }
                }
            }
        }
        compose.waitForIdle()
        captureRoboImage("build/outputs/roborazzi/corners_${if (dark) "dark" else "light"}.png") {
            BitChordTheme(darkTheme = dark) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text("plain rounded (G1)", fontSize = 13.sp, color = MaterialTheme.colorScheme.onBackground)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { radii.forEach { r -> Cell(r, g3 = false) } }
                    Text("G3 continuous", fontSize = 13.sp, color = MaterialTheme.colorScheme.onBackground)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { radii.forEach { r -> Cell(r, g3 = true) } }
                    Text("24, larger", fontSize = 13.sp, color = MaterialTheme.colorScheme.onBackground)
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        BigCell(24.dp, g3 = false)
                        BigCell(24.dp, g3 = true)
                    }
                }
            }
        }
    }

    @Composable
    private fun Cell(radius: Dp, g3: Boolean) {
        val shape = if (g3) RoundedCornerShape(radius).continuous() else RoundedCornerShape(radius)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            androidx.compose.foundation.layout.Box(
                Modifier
                    .size(56.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant, shape),
            )
            Text(
                text = radius.value.toInt().toString(),
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    @Composable
    private fun BigCell(radius: Dp, g3: Boolean) {
        val shape = if (g3) RoundedCornerShape(radius).continuous() else RoundedCornerShape(radius)
        androidx.compose.foundation.layout.Box(
            Modifier
                .size(150.dp)
                .background(Color(0xFF3B6EA5), shape),
        )
    }
}
