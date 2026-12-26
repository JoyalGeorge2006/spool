package com.music.bitchord.data

import com.music.bitchord.data.model.KeyedMix
import com.music.bitchord.data.model.ShelfItem
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * What the Radio page's stored copy costs to read, printed so a CI log carries
 * the number.
 *
 * The page it replaces is one YouTube Music browse (two when the app's language
 * is not English) before any station tile exists. The stored copy has to be
 * cheap enough to be worth painting ahead of that request — a few milliseconds,
 * not a second — or it is only a second way to be slow.
 */
class MixesCacheCostTest {

    /** A page the size a real account's is: named stations, My Mixes, moods. */
    private fun page(count: Int): List<KeyedMix> = (1..count).map { i ->
        KeyedMix(
            item = ShelfItem(
                title = "Mix number $i",
                subtitle = "from your top artists · English, Malayalam",
                thumbnailUrl = "https://lh3.googleusercontent.com/abc$i=w544-h544-l90-rj",
                videoId = null,
                browseId = "VLPL$i" + "x".repeat(24),
            ),
            englishTitle = "Mix number $i",
        )
    }

    @Test
    fun aSixtyMixPageReadsBackInAFewMilliseconds() {
        val file = Files.createTempFile("mixes-cost", ".json").toFile().also { it.delete() }
        try {
            val mixes = page(60)

            // Warm the serializer, then time the pass that a tap actually pays.
            MixesCache.write(file, "listener", mixes)
            MixesCache.read(file, "listener")

            var writeMs = Long.MAX_VALUE
            var readMs = Long.MAX_VALUE
            repeat(5) {
                val w0 = System.nanoTime()
                MixesCache.write(file, "listener", mixes)
                writeMs = minOf(writeMs, (System.nanoTime() - w0) / 1_000_000)
                val r0 = System.nanoTime()
                val read = MixesCache.read(file, "listener")
                readMs = minOf(readMs, (System.nanoTime() - r0) / 1_000_000)
                assertNotNull(read)
                assertTrue(read.size == 60)
            }

            println("mixes-cache: write=${writeMs}ms read=${readMs}ms file=${file.length()}B mixes=60")

            // Generous, because a CI runner is shared: this is a guard against a
            // page that grew into something you would notice, not a benchmark.
            assertTrue(readMs < 250, "reading a stored Radio page took ${readMs}ms")
        } finally {
            file.delete()
        }
    }
}
