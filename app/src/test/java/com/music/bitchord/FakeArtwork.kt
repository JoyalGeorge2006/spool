package com.music.bitchord

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import coil3.ImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.SingletonImageLoader
import coil3.test.FakeImage
import coil3.test.FakeImageLoaderEngine

/**
 * A cover loader for screenshot tests.
 *
 * Every cover in the app is a remote URL loaded through Coil, so a render of a
 * screen with artwork in it drew nothing at all: there was no way to prove an
 * image change with pixels. This installs a loader that answers every request
 * with one flat colour, so a render shows a cover that is unmistakably the
 * injected one, and never touches the network.
 *
 * Two colours, not one: a URL under /cover/ is the real cover a screen asked
 * its queue for, and anything else is the stand-in the screen draws while it
 * waits. One colour for both would make the two renders look the same and prove
 * nothing; with two, the before picture is slate and the after picture is
 * green, which is the change itself.
 */
object FakeArtwork {

    /** The colour a real cover draws as. Bright and unnatural, so it cannot be mistaken for one. */
    val COVER = Color(0xFF1EE8B0)

    /** The colour a stand-in draws as: what a tile shows before its cover lands. */
    val STAND_IN = Color(0xFF3A4A5A)

    /** A cover URL, as the screens build one when their queue answers. */
    private const val COVER_PATH = "/cover/"

    @OptIn(DelicateCoilApi::class)
    fun install(colour: Color = COVER, standIn: Color = STAND_IN) {
        val engine = FakeImageLoaderEngine.Builder()
            .intercept({ it is String && it.contains(COVER_PATH) }, FakeImage(width = 480, height = 480, color = colour.toArgb()))
            .default(FakeImage(width = 480, height = 480, color = standIn.toArgb()))
            .build()
        SingletonImageLoader.setUnsafe { context ->
            ImageLoader.Builder(context)
                .components { add(engine) }
                .build()
        }
    }
}
