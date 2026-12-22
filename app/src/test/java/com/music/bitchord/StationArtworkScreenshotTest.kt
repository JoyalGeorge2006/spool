@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
package com.music.bitchord

import coil3.SingletonImageLoader
import coil3.request.crossfade
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import com.music.bitchord.data.model.*
import com.music.bitchord.ui.screens.TopPicksShelf
import com.music.bitchord.ui.theme.BitChordTheme
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel7)
abstract class StationArtworkScreenshotTestBase {
    @get:Rule val compose = createComposeRule()
    private fun fixture(): String {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val file = File(context.cacheDir, "station-cover-1200.png")
        val bitmap = Bitmap.createBitmap(1200, 1200, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap); val paint = Paint().apply { isAntiAlias = true }
        canvas.drawColor(android.graphics.Color.MAGENTA) // 24px embedded edge must disappear with crop
        paint.color = android.graphics.Color.rgb(42, 72, 92); canvas.drawRect(24f,24f,1176f,1176f,paint)
        paint.color = android.graphics.Color.rgb(238,191,105); canvas.drawCircle(600f,530f,260f,paint)
        paint.color = android.graphics.Color.rgb(42,72,92); canvas.drawCircle(600f,530f,75f,paint)
        paint.color = android.graphics.Color.WHITE;paint.textSize=72f
        canvas.drawText("TEST COVER",370f,1000f,paint)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) };bitmap.recycle()
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds=true }
        android.graphics.BitmapFactory.decodeFile(file.path,bounds)
        assertEquals(1200,bounds.outWidth);assertEquals(1200,bounds.outHeight)
        return file.toURI().toString()
    }
    @OptIn(coil3.annotation.DelicateCoilApi::class)
    protected fun shot(dark: Boolean,width: Int,large: Boolean=false,state: String="loaded") {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val original = SingletonImageLoader.get(context)
        // Still-pixel fixture: preserve the production decoder/fetcher components,
        // disable only its transition. Callback success does not prove a
        // CrossfadePainter has advanced under Robolectric's separate clocks.
        val stillLoader = original.newBuilder().crossfade(false).build()
        SingletonImageLoader.setUnsafe(stillLoader)
        try { shotWithStillLoader(dark, width, large, state) }
        finally { SingletonImageLoader.setUnsafe(original) }
    }
    private fun shotWithStillLoader(dark: Boolean,width: Int,large: Boolean,state: String) {
        V6ScreenshotTest().installUiHost()
        val uri = when(state) { "loaded" -> fixture(); "error" -> "file:///no-such-station-cover.png";else -> null }
        val picks = listOf(TopPickKind.PERSONAL_STATION,TopPickKind.DISCOVERY_STATION).map { kind ->
            val q=listOf(Song("exact:${kind.name}","Fixture song","Fixture artist",uri))
            TopPick(kind,images=listOfNotNull(uri),watch=WatchTarget("queue:${kind.name}"),preparedSongs=q)
        }
        val taps=mutableListOf<TopPick>()
        compose.setContent { CompositionLocalProvider(LocalDensity provides Density(1f,if(large)2f else 1f)) {
            BitChordTheme(darkTheme=dark) {
                // Tall enough for the card at its real 3:4. BitChord's cards are wider than
                    // the ones this frame was sized for, so a short frame clamped their height
                    // and the art measured 0.867 instead of 0.75.
                    Box(Modifier.width(width.dp).height(if(large)640.dp else 420.dp).background(MaterialTheme.colorScheme.background).testTag("station-frame")) {
                    TopPicksShelf(picks,null,{pick,_->taps+=pick},null)
                }
            }
        } }
        // The row is BitChord's now: the two station cards draw their own art
        // rather than a collage of the queue's covers, so what this proves is
        // that the art is drawn, that it is colour rather than the theme's grey
        // surface, and that the card is the row's shape.
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("station-art-drawn",useUnmergedTree=true).fetchSemanticsNodes().size==2 }
        repeat(16) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper(64L, java.util.concurrent.TimeUnit.MILLISECONDS)
            compose.mainClock.advanceTimeBy(64L)
            compose.waitForIdle()
        }
        val out = File("build/outputs/roborazzi/station_${state}_${width}_${if(large)"2x" else "1x"}_${if(dark)"dark" else "light"}.png")
        out.parentFile?.mkdirs()
        compose.onNodeWithTag("station-frame").captureRoboImage(out.absolutePath,
            RoborazziOptions(taskType = RoborazziTaskType.Record))
        val frame = android.graphics.BitmapFactory.decodeFile(out.absolutePath)
        var coloured = 0
        for (y in 0 until frame.height step 4) for (x in 0 until frame.width step 4) {
            val c = frame.getPixel(x, y)
            val r = android.graphics.Color.red(c)
            val g = android.graphics.Color.green(c)
            val b = android.graphics.Color.blue(c)
            if (maxOf(r, g, b) - minOf(r, g, b) > 60) coloured++
        }
        assertTrue("station art never drew: the frame carries no colour", coloured > 200)
        val artBounds = compose.onAllNodesWithTag("station-art-drawn",useUnmergedTree=true).onFirst().fetchSemanticsNode().boundsInRoot
        val ratio = artBounds.width / artBounds.height
        assertTrue("station card should be the row's 3:4 portrait, was $ratio", kotlin.math.abs(ratio - 0.75f) < 0.05f)
        frame.recycle()
        compose.onNodeWithText("Your Station").performClick()
        compose.runOnIdle { assertEquals(picks.first().watch,taps.single().watch);assertEquals(picks.first().preparedSongs,taps.single().preparedSongs) }
        run {
            val out = File("build/outputs/roborazzi/station_${state}_${width}_${if(large)"2x" else "1x"}_${if(dark)"dark" else "light"}.png")
            out.parentFile?.mkdirs()
            compose.onNodeWithTag("station-frame").captureRoboImage(out.absolutePath,
                RoborazziOptions(taskType = RoborazziTaskType.Record))
        }
    }
}

class StationArtworkScreenshotTest_loaded320light : StationArtworkScreenshotTestBase() { @Test fun verify() = shot(false,320) }
class StationArtworkScreenshotTest_loaded320dark : StationArtworkScreenshotTestBase() { @Test fun verify() = shot(true,320) }
class StationArtworkScreenshotTest_loaded390light : StationArtworkScreenshotTestBase() { @Test fun verify() = shot(false,390) }
class StationArtworkScreenshotTest_loaded390dark : StationArtworkScreenshotTestBase() { @Test fun verify() = shot(true,390) }
class StationArtworkScreenshotTest_large320light : StationArtworkScreenshotTestBase() { @Test fun verify() = shot(false,320,true) }
class StationArtworkScreenshotTest_large320dark : StationArtworkScreenshotTestBase() { @Test fun verify() = shot(true,320,true) }
class StationArtworkScreenshotTest_large390light : StationArtworkScreenshotTestBase() { @Test fun verify() = shot(false,390,true) }
class StationArtworkScreenshotTest_large390dark : StationArtworkScreenshotTestBase() { @Test fun verify() = shot(true,390,true) }
class StationArtworkScreenshotTest_missingLight : StationArtworkScreenshotTestBase() { @Test fun verify() = shot(false,390,state="missing") }
class StationArtworkScreenshotTest_missingDark : StationArtworkScreenshotTestBase() { @Test fun verify() = shot(true,390,state="missing") }
class StationArtworkScreenshotTest_errorLight : StationArtworkScreenshotTestBase() { @Test fun verify() = shot(false,390,state="error") }
class StationArtworkScreenshotTest_errorDark : StationArtworkScreenshotTestBase() { @Test fun verify() = shot(true,390,state="error") }
