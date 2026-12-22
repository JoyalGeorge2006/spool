package com.music.bitchord

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import android.os.Looper
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.util.concurrent.ListenableFuture
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.ThemeMode
import com.music.bitchord.playback.PlaybackService
import com.music.bitchord.playback.toMediaItem
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

/**
 * A real device screenshot of the mini player, on an emulator.
 *
 * The point of this class is pixels a person can look at, not assertions about
 * a renderer: it plays a real audio file through the production playback
 * service, waits until the session reports READY with the position actually
 * advancing, then captures the whole screen through the OS framebuffer
 * (status bar included) with the app's own mini player and bottom bar on it.
 *
 * What is a fixture and what is not, so a viewer is not misled:
 * - The track is a generated 440 Hz WAV on the device's own disk. The player,
 *   the session, the mini player and the bar are the shipping components.
 * - The cover is a generated PNG, not YouTube artwork: the emulator has no
 *   signed-in account, so there is no catalogue to take a real cover from.
 * - The page behind the mini player has no catalogue content for the same
 *   reason. Settings is captured because it renders without an account.
 */
@RunWith(JUnit4::class)
class MiniPlayerDeviceShotTest {

    @get:Rule val compose = createAndroidComposeRule<MainActivity>(
        effectContext = kotlinx.coroutines.test.StandardTestDispatcher(),
    )

    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    private fun save(name: String, bitmap: Bitmap) {
        val dir = instrumentation.targetContext.getExternalFilesDir(null)
        val out = File(dir, "$name.png")
        FileOutputStream(out).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        check(out.exists() && out.length() > 0) { "pixel capture failed for $name" }
        println("SHOT-SAVED ${out.absolutePath} bytes=${out.length()}")
    }

    /**
     * Full screen including the system status bar. Waits for a committed
     * hardware frame first, so the capture cannot land between a state change
     * and the frame that shows it.
     */
    private fun shot(name: String) {
        compose.mainClock.advanceTimeBy(1200)
        compose.waitForIdle()
        val committed = CountDownLatch(1)
        compose.runOnUiThread {
            val view = compose.activity.window.decorView
            check(view.isHardwareAccelerated) { "OS capture requires a hardware frame commit" }
            view.viewTreeObserver.registerFrameCommitCallback(Runnable { committed.countDown() })
            view.postInvalidateOnAnimation()
        }
        try {
            check(committed.await(10, TimeUnit.SECONDS)) { "no committed frame before capture $name" }
        } finally {
            compose.runOnUiThread {
                compose.activity.window.decorView.viewTreeObserver
                    .unregisterFrameCommitCallback(Runnable { committed.countDown() })
            }
        }
        val captured = instrumentation.uiAutomation.takeScreenshot()
        checkNotNull(captured) { "OS framebuffer capture returned nothing for $name" }
        save(name, captured)
        captured.recycle()
    }

    /** One second of 440 Hz mono 16-bit PCM, long enough to outlive the test. */
    private fun writeTone(file: File) {
        val rate = 44_100
        val samples = rate * 120
        val bytes = ByteBuffer.allocate(44 + samples * 2).order(ByteOrder.LITTLE_ENDIAN)
        bytes.put("RIFF".toByteArray()).putInt(36 + samples * 2).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1.toShort()).putShort(1.toShort()).putInt(rate).putInt(rate * 2)
            .putShort(2.toShort()).putShort(16.toShort()).put("data".toByteArray()).putInt(samples * 2)
        repeat(samples) { i ->
            bytes.putShort((kotlin.math.sin(2 * Math.PI * 440 * i / rate) * 1200).toInt().toShort())
        }
        file.writeBytes(bytes.array())
    }

    /** A square cover in the app's own palette, so the artwork slot is real pixels. */
    private fun writeCover(file: File) {
        val size = 1200
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint().apply { isAntiAlias = true }
        canvas.drawColor(android.graphics.Color.rgb(238, 74, 106))
        paint.color = android.graphics.Color.rgb(255, 149, 72)
        canvas.drawRect(0f, 0f, size * 0.62f, size.toFloat(), paint)
        paint.color = android.graphics.Color.rgb(120, 46, 120)
        canvas.drawCircle(size * 0.78f, size * 0.3f, size * 0.34f, paint)
        paint.color = android.graphics.Color.rgb(255, 255, 255)
        canvas.drawCircle(size * 0.34f, size * 0.72f, size * 0.1f, paint)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    private fun theme(dark: Boolean) {
        instrumentation.uiAutomation
            .executeShellCommand("cmd uimode night " + if (dark) "yes" else "no").close()
        AppSettings.setThemeMode(if (dark) ThemeMode.DARK else ThemeMode.LIGHT)
        Thread.sleep(2000)
        compose.waitForIdle()
    }

    private fun completeOnboarding() {
        AppSettings.setOnboardingComplete()
        AppSettings.setDiwaliGreetingShown()
        compose.waitForIdle()
        Thread.sleep(2500)
        compose.waitForIdle()
    }

    private fun openSettings() {
        val accountButton = hasClickAction() and (
            hasContentDescription("Settings") or hasAnyDescendant(hasContentDescription("Settings"))
            )
        compose.waitUntil(15_000) {
            compose.onAllNodes(accountButton, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodes(accountButton, useUnmergedTree = true)[0].performClick()
        compose.waitUntil(15_000) {
            compose.onAllNodesWithText("Settings").fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithTag("header-profile-surface", useUnmergedTree = true)
                    .fetchSemanticsNodes().isEmpty()
        }
        Thread.sleep(1500)
        compose.waitForIdle()
    }

    private fun playFixture(context: android.content.Context): MediaController {
        val wave = File(context.cacheDir, "mini-player-fixture.wav").also(::writeTone)
        val cover = File(context.cacheDir, "mini-player-cover.png").also(::writeCover)
        val song = Song(
            videoId = "device-shot-track",
            title = "Midnight Rain",
            artist = "Nova Rae",
            thumbnailUrl = Uri.fromFile(cover).toString(),
            durationText = "2:00",
            localUri = Uri.fromFile(wave).toString(),
        )
        lateinit var future: ListenableFuture<MediaController>
        compose.runOnUiThread {
            future = MediaController.Builder(
                context,
                SessionToken(context, ComponentName(context, PlaybackService::class.java)),
            ).setApplicationLooper(Looper.getMainLooper()).buildAsync()
        }
        val controller = future.get(20, TimeUnit.SECONDS)
        compose.runOnUiThread {
            controller.setMediaItem(song.toMediaItem())
            controller.prepare()
            controller.play()
        }
        // READY and playing on the real session is the claim; the screenshot
        // below is worth nothing if the player is only pretending.
        compose.waitUntil(45_000) {
            var playing = false
            compose.runOnUiThread {
                playing = controller.playbackState == Player.STATE_READY &&
                    controller.isPlaying && controller.playerError == null
            }
            playing
        }
        var startedAt = 0L
        compose.runOnUiThread { startedAt = controller.currentPosition }
        compose.waitUntil(15_000) {
            var progressed = false
            compose.runOnUiThread {
                progressed = controller.currentPosition >= startedAt + 250 &&
                    controller.isPlaying && controller.playerError == null
            }
            progressed
        }
        println("MINI-PLAYER-PLAYING state=${controller.playbackState} playing=${controller.isPlaying} " +
            "position=${controller.currentPosition} item=${controller.currentMediaItem?.mediaId}")
        return controller
    }

    @Test fun miniPlayerScreenshotsOnDevice() {
        val context = instrumentation.targetContext
        theme(dark = false)
        completeOnboarding()
        val controller = playFixture(context)
        try {
            // The mini player only exists when the session has a current song,
            // so its title being on screen is the proof it is drawn.
            compose.waitUntil(20_000) {
                compose.onAllNodesWithText("Midnight Rain", useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            Thread.sleep(2000)
            compose.waitForIdle()
            shot("mini_player_device_home_light")
            openSettings()
            shot("mini_player_device_settings_light")
            theme(dark = true)
            shot("mini_player_device_settings_dark")
            assertTrue(
                "mini player must still be on screen after the theme change",
                compose.onAllNodesWithText("Midnight Rain", useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty(),
            )
        } finally {
            compose.runOnUiThread { controller.release() }
        }
    }
}
