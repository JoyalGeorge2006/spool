package com.music.bitchord.ui.screens

import com.music.bitchord.data.model.ROW_ART_PX
import com.music.bitchord.data.model.TopPick
import com.music.bitchord.data.model.TopPickKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The row warms covers before the cards draw them, and it is only worth doing
 * if the warmed URL is the one the card then asks for. See [prefetchUrlsFor].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PrefetchUrlsTest {

    private val google = "https://yt3.googleusercontent.com/abc=w60-h60-l90-rj"
    private val apple = "https://is1-ssl.mzstatic.com/image/thumb/Music/abc/100x100bb.jpg"

    private fun pick(kind: TopPickKind, vararg images: String) =
        TopPick(kind = kind, title = "t", images = images.toList())

    @Test
    fun aDialWarmsTheHalfSizeItsCollageCellsAskFor() {
        val urls = prefetchUrlsFor(pick(TopPickKind.MOOD, google), cardPx = 720)

        assertEquals(1, urls.size)
        assertTrue(urls.single().contains("w360-h360"), urls.single())
    }

    @Test
    fun theReleaseWarmsTheCardSizeThroughTheSameCropTheCardUses() {
        val urls = prefetchUrlsFor(pick(TopPickKind.LATEST_RELEASE, google), cardPx = 720)

        assertEquals(1, urls.size)
        assertTrue(urls.single().contains("w720-h720-p-l90-rj"), urls.single())
    }

    @Test
    fun theFeaturedArtistWarmsTheCardAndTheRowSizeItsStandInUses() {
        val urls = prefetchUrlsFor(pick(TopPickKind.FEATURED_ARTIST, apple), cardPx = 720)

        assertEquals(2, urls.size)
        assertEquals("https://is1-ssl.mzstatic.com/image/thumb/Music/abc/720x720cc.jpg", urls[0])
        assertEquals("https://is1-ssl.mzstatic.com/image/thumb/Music/abc/${ROW_ART_PX}x${ROW_ART_PX}cc.jpg", urls[1])
    }

    @Test
    fun theArtistCollageWarmsItsBackdropAtTheSizeTheBackdropAsksFor() {
        val urls = prefetchUrlsFor(pick(TopPickKind.ARTIST_AND_SIMILAR, apple), cardPx = 720)

        assertEquals(1, urls.size)
        assertTrue(urls.single().endsWith("/64x64cc.jpg"), urls.single())
    }

    @Test
    fun aCardWithNoImageWarmsNothing() {
        assertEquals(emptyList(), prefetchUrlsFor(pick(TopPickKind.LATEST_RELEASE), cardPx = 720))
    }
}
