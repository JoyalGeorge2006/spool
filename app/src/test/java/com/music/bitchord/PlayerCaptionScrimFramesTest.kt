@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
package com.music.bitchord

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import com.music.bitchord.ui.components.ArtworkCaptionScrim
import com.music.bitchord.ui.components.CaptionEdge
import com.music.bitchord.ui.theme.BitChordTheme
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The caption scrim, both ways, on one cover and one caption.
 *
 * Frame one draws the caption straight on the artwork. Frame two draws
 * [ArtworkCaptionScrim] itself, which is what ships: a black gradient from
 * nothing at the card's middle to solid at the caption's edge, over the foot
 * half of the card. Everything else in the two frames is identical, so the
 * only difference between them is the scrim.
 *
 * This test used to carry a third frame with the twelve-stop eased ramp that
 * was tried in place of this one. The owner picked this one on his own cover
 * and the ramp is gone, so the frame that showed it is gone with it: a test
 * that draws material the app does not ship is a test that can pass while the
 * app is wrong.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class PlayerCaptionScrimFramesTest {
    @get:Rule val compose = createComposeRule()

    private val title = "Second Heart Break"
    private val byline = "Vishnu Vijay \u00b7 Bethlehem Kudumba Unit"
    private val longCaption =
        "Playing from the album you had on repeat this week, picked up where you left off at 0:07"

    private fun cover(): ImageBitmap {
        val bytes = javaClass.classLoader!!.getResourceAsStream("scrim/cover.jpg")!!.readBytes()
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        return bitmap.asImageBitmap()
    }

    @Composable
    private fun Frame(label: String, tag: String, scrim: @Composable BoxScope.() -> Unit) {
        Column(
            Modifier.width(340.dp).height(700.dp)
                .background(Color(0xFF14151A))
                .testTag(tag),
        ) {
            Text(
                text = label,
                color = Color(0xFFB9BCC4),
                fontSize = 13.sp,
                modifier = Modifier.padding(start = 20.dp, top = 18.dp, bottom = 14.dp),
            )
            Box(Modifier.padding(horizontal = 20.dp).size(300.dp).clip(RoundedCornerShape(12.dp))) {
                Image(
                    bitmap = cover(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(300.dp),
                )
                scrim()
                Column(Modifier.align(Alignment.BottomStart).padding(14.dp)) {
                    Text(title, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Medium)
                    Text(byline, color = Color(0xFFE8EAEE), fontSize = 12.sp)
                    Text(longCaption, color = Color(0xFFE8EAEE), fontSize = 12.sp, lineHeight = 16.sp)
                }
            }
        }
    }

    @Test
    fun frames() {
        val options = RoborazziOptions(taskType = RoborazziTaskType.Record)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
                BitChordTheme(darkTheme = true) {
                    Row(Modifier.testTag("scrim-row")) {
                        Frame("1  No scrim", "frame-none") { }
                        Frame("2  Shipped scrim: black gradient, solid at the foot", "frame-shipped") {
                            ArtworkCaptionScrim(
                                modifier = Modifier.matchParentSize(),
                                hazeState = null,
                                edge = CaptionEdge.Bottom,
                            )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        repeat(8) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper(64L, java.util.concurrent.TimeUnit.MILLISECONDS)
            compose.mainClock.advanceTimeBy(64L)
            compose.waitForIdle()
        }
        val dir = File("build/outputs/roborazzi")
        dir.mkdirs()
        compose.onNodeWithTag("scrim-row").captureRoboImage(File(dir, "player_scrim_sheet.png").absolutePath, options)
        compose.onNodeWithTag("frame-none").captureRoboImage(File(dir, "player_scrim_1_none.png").absolutePath, options)
        compose.onNodeWithTag("frame-shipped").captureRoboImage(File(dir, "player_scrim_2_shipped.png").absolutePath, options)
        println("PLAYER-SCRIM frames written to ${dir.absolutePath}")
    }
}
