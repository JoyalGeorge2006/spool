package com.music.bitchord

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A widget draws its cover into a software Canvas, and a software Canvas cannot
 * take a hardware bitmap: `drawBitmap` throws IllegalArgumentException and the
 * widget is left with no artwork at all.
 *
 * The app-wide image loader allows hardware bitmaps on every phone with a real
 * GPU — see `BitChordApplication.newImageLoader` — so each request the widget
 * package builds has to opt out itself. It did not, and every widget on a real
 * phone showed a title, a transport and an empty box.
 *
 * The check lives here because no emulator can catch the mistake: the loader
 * turns hardware bitmaps off on an emulated GPU, so the bug is invisible on
 * every machine this project can build and test on, and visible only on the
 * phone. Reading the sources is cheap, and it runs everywhere.
 */
class WidgetArtworkHardwareTest {

    @Test
    fun widgetArtworkRequestsOptOutOfHardwareBitmaps() {
        val widgetDir = generateSequence(File("").absoluteFile) { it.parentFile }
            .take(6)
            .map { File(it, "app/src/main/java/com/music/bitchord/widget") }
            .firstOrNull { it.isDirectory }
        assertTrue("the widget sources were not found from ${File("").absolutePath}", widgetDir != null)

        val sources = widgetDir!!.walkTopDown().filter { it.extension == "kt" }.toList()
        assertTrue("the widget package has no sources", sources.isNotEmpty())

        val requests = sources.filter { it.readText().contains("ImageRequest.Builder") }
        assertTrue("no image request is built in the widget package", requests.isNotEmpty())

        for (file in requests) {
            assertTrue(
                "${file.name} builds an image request without allowHardware(false). On a phone " +
                    "the cover arrives as a hardware bitmap, the software Canvas refuses to draw " +
                    "it, and the widget shows an empty box.",
                file.readText().contains(".allowHardware(false)"),
            )
        }
    }
}
