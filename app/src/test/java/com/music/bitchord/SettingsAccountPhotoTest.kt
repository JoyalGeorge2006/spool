package com.music.bitchord

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.crossfade
import kotlinx.coroutines.runBlocking
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers.Pixel7
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import com.music.bitchord.ui.components.AccountAvatar
import com.music.bitchord.ui.screens.SettingsGroup
import com.music.bitchord.ui.screens.SettingsRow
import com.music.bitchord.ui.screens.SpoolSettingsSurface
import com.music.bitchord.ui.theme.BitChordTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * The Settings account row, with a photo that actually arrives.
 *
 * The row shipped twice without a face and both times the reason was invisible
 * from the code: first the approved detail layout dropped the row's whole icon
 * slot, then the account menu answered without a photo and nothing else was
 * asked. Every test that rendered this row until now passed `photoUrl = null`,
 * which is why a row that could not draw a photo looked tested.
 *
 * This one hands the row a real image over a `file://` URL, so it exercises the
 * same path a network photo takes (Coil request, decode, draw) without a
 * network, and then reads the pixel back out of the render: the circle has to
 * be the fixture's colour, not the initials disc that stands in when there is
 * nothing to draw.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = Pixel7)
class SettingsAccountPhotoTest {

    @get:Rule val compose = createComposeRule()

    /** A solid green square, nowhere near the tint initials would get. */
    private fun photoFile(): String {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = File(context.cacheDir, "account-photo-fixture.png")
        val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(PHOTO_COLOR)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return "file://${file.absolutePath}"
    }

    private fun row(photoUrl: String?, tag: String): @Composable () -> Unit = {
        BitChordTheme(darkTheme = true) {
            SpoolSettingsSurface {
                Column(Modifier.fillMaxWidth().testTag(tag)) {
                    SettingsGroup(topSpacing = 0.dp) {
                        SettingsRow(
                            iconTile = false,
                            monochromeBadge = true,
                            showIconInDetail = true,
                            iconContent = {
                                AccountAvatar(
                                    name = "Joyal George",
                                    photoUrl = photoUrl,
                                    signedIn = true,
                                    size = 32.dp,
                                )
                                Spacer(Modifier.width(16.dp))
                            },
                            title = "Joyal George",
                            subtitle = "joyal.george@gmail.com",
                        )
                    }
                }
            }
        }
    }

    @Test
    fun photoArrivesAndIsDrawn() {
        val url = photoFile()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val original = SingletonImageLoader.get(context)
        // No crossfade: the capture happens a few frames in and a fade would
        // leave the circle half-drawn for reasons that have nothing to do with
        // the row.
        SingletonImageLoader.setUnsafe(original.newBuilder().crossfade(false).build())
        try {
            // Prove Coil can read the fixture before the row is judged on it,
            // and warm the cache so the draw is not a race with the decode.
            val warm = runBlocking {
                SingletonImageLoader.get(context).execute(
                    ImageRequest.Builder(context).data(url).size(64).build(),
                )
            }
            assertTrue("the fixture image did not load: $warm", warm is SuccessResult)
            compose.setContent(row(url, "account-row-with-photo"))
            val frame = settle("account-row-with-photo", "account_row_photo")
            val centre = centreOfAvatar(frame)
            assertTrue(
                "the avatar drew ${describe(centre)} instead of the photo",
                isPhoto(centre),
            )
        } finally {
            SingletonImageLoader.setUnsafe(original)
        }
    }

    @Test
    fun withoutAPhotoTheRowFallsBackToInitials() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val original = SingletonImageLoader.get(context)
        SingletonImageLoader.setUnsafe(original.newBuilder().crossfade(false).build())
        try {
            compose.setContent(row(null, "account-row-without-photo"))
            val frame = settle("account-row-without-photo", "account_row_no_photo")
            val centre = centreOfAvatar(frame)
            assertTrue(
                "the avatar drew the photo colour with no photo to draw: ${describe(centre)}",
                !isPhoto(centre),
            )
        } finally {
            SingletonImageLoader.setUnsafe(original)
        }
    }

    /** Let the request, the decode and the draw all land, then capture. */
    private fun settle(tag: String, name: String): Bitmap {
        repeat(40) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper(64L, java.util.concurrent.TimeUnit.MILLISECONDS)
            compose.mainClock.advanceTimeBy(64L)
            compose.waitForIdle()
        }
        val out = File("build/outputs/roborazzi/$name.png")
        out.parentFile?.mkdirs()
        compose.onNodeWithTag(tag)
            .captureRoboImage(
                out.absolutePath,
                RoborazziOptions(taskType = RoborazziTaskType.Record),
            )
        return checkNotNull(BitmapFactory.decodeFile(out.absolutePath)) { "no frame written" }
    }

    private fun centreOfAvatar(frame: Bitmap): Int {
        val bounds = compose.onNodeWithTag("account-avatar", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val x = (bounds.left + bounds.width / 2f).toInt().coerceIn(0, frame.width - 1)
        val y = (bounds.top + bounds.height / 2f).toInt().coerceIn(0, frame.height - 1)
        return frame.getPixel(x, y)
    }

    private fun isPhoto(pixel: Int): Boolean {
        val r = Color.red(pixel)
        val g = Color.green(pixel)
        val b = Color.blue(pixel)
        return g > 90 && g > r + 30 && g > b + 30
    }

    private fun describe(pixel: Int): String =
        "#%02X%02X%02X".format(Color.red(pixel), Color.green(pixel), Color.blue(pixel))

    private companion object {
        const val PHOTO_COLOR = 0xFF2E7D32.toInt()
    }
}
