package com.music.bitchord.data

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The Explore cover cache's two limits and its one exception: a cover inside
 * its age, a cover past it, and a category that has no cover at all.
 */
class ExploreArtworkCacheTest {

    private val day = 24L * 60 * 60 * 1000

    private fun tempFile(): File = Files.createTempFile("explore-artwork", ".json").toFile().also { it.delete() }

    private fun fileWith(contents: String): File =
        Files.createTempFile("explore-artwork", ".json").toFile().also { it.writeText(contents) }

    @Test
    fun aRoundTripKeepsEveryCover() {
        val file = tempFile()
        val entries = mapOf(
            ExploreArtworkCache.key("IN", "FEmusic_moods_and_genres_category", "chill") to "https://example.test/chill.jpg",
            ExploreArtworkCache.key("IN", "FEmusic_moods_and_genres_category", "sad") to "https://example.test/sad.jpg",
        )

        ExploreArtworkCache.write(file, entries, now = 1_000)

        assertEquals(entries, ExploreArtworkCache.read(file, now = 1_000))
    }

    @Test
    fun aCoverOlderThanTheAgeLimitIsDroppedSoItGetsAskedAgain() {
        val file = tempFile()
        val key = ExploreArtworkCache.key("IN", "FEmusic_moods_and_genres_category", "chill")
        ExploreArtworkCache.write(file, mapOf(key to "https://example.test/chill.jpg"), now = 1_000)

        assertEquals(
            emptyMap(),
            ExploreArtworkCache.read(file, now = 1_000 + ExploreArtworkCache.MAX_AGE_MS + 1),
        )
        assertTrue(ExploreArtworkCache.read(file, now = 1_000 + ExploreArtworkCache.MAX_AGE_MS).isNotEmpty())
    }

    @Test
    fun aCoverlessCategoryIsRememberedAsAMiss() {
        // An empty url is an answer: this category has nothing behind it. Keeping
        // it is what stops it being asked about on every visit.
        val file = tempFile()
        val key = ExploreArtworkCache.key("IN", "FEmusic_moods_and_genres_category", "empty")
        ExploreArtworkCache.write(file, mapOf(key to ""), now = 1_000)

        val back = ExploreArtworkCache.read(file, now = 1_000)

        assertEquals(mapOf(key to ""), back)
    }

    @Test
    fun aFileFromBeforeTheTimestampExistedIsAgedByTheFile() {
        // Files written by the previous build carry no per-entry time. They are
        // as old as the file itself, not brand new and not infinitely old.
        val file = fileWith(
            """{"entries":[{"key":"IN:a:b","url":"https://example.test/b.jpg"}],"at":1000}""",
        )

        assertEquals(mapOf("IN:a:b" to "https://example.test/b.jpg"), ExploreArtworkCache.read(file, now = 2_000))
        assertEquals(emptyMap(), ExploreArtworkCache.read(file, now = 1_000 + ExploreArtworkCache.MAX_AGE_MS + 1))
    }

    @Test
    fun theOldestEntriesAreDroppedPastTheCap() {
        val file = tempFile()
        val entries = (1..(ExploreArtworkCache.MAX_ENTRIES + 10)).associate { i -> "key$i" to "https://example.test/$i.jpg" }

        ExploreArtworkCache.write(file, entries, now = 1_000)

        val back = ExploreArtworkCache.read(file, now = 1_000)
        assertEquals(ExploreArtworkCache.MAX_ENTRIES, back.size)
        assertTrue("key1" !in back, "the oldest ten are gone")
        assertTrue("key${ExploreArtworkCache.MAX_ENTRIES + 10}" in back, "the newest are kept")
    }

    @Test
    fun anUnreadableFileIsAnEmptyCacheNotACrash() {
        assertEquals(emptyMap(), ExploreArtworkCache.read(fileWith("not json"), now = 1_000))
        assertEquals(emptyMap(), ExploreArtworkCache.read(File("/nonexistent/x.json"), now = 1_000))
    }

    @Test
    fun aSmallerWriteKeepsTheCoversTheFileAlreadyHad() {
        val file = tempFile()
        try {
            ExploreArtworkCache.write(
                file,
                (1..12).associate { "US:category:$it" to "https://example.test/$it.jpg" },
                now = 1_000,
            )
            // A later session that has resolved one cover so far and writes
            // before it has read. This used to leave a one-entry file.
            ExploreArtworkCache.write(file, mapOf("US:category:99" to "https://example.test/99.jpg"), now = 1_000)

            val read = ExploreArtworkCache.read(file, now = 1_000)

            assertEquals(13, read.size)
            assertEquals("https://example.test/1.jpg", read["US:category:1"])
            assertEquals("https://example.test/99.jpg", read["US:category:99"])
        } finally {
            file.delete()
        }
    }

    @Test
    fun aRememberedMissSurvivesAnotherWrite() {
        val file = tempFile()
        try {
            ExploreArtworkCache.write(file, mapOf("US:category:1" to ""), now = 1_000)
            ExploreArtworkCache.write(file, mapOf("US:category:2" to "https://example.test/2.jpg"), now = 1_000)

            val read = ExploreArtworkCache.read(file, now = 1_000)

            assertEquals(2, read.size)
            assertEquals("", read["US:category:1"])
        } finally {
            file.delete()
        }
    }

    @Test
    fun twoWritersAtOnceLoseNothing() {
        val file = tempFile()
        try {
            val one = (1..6).associate { "US:category:a$it" to "https://example.test/a$it.jpg" }
            val other = (1..6).associate { "US:category:b$it" to "https://example.test/b$it.jpg" }
            val start = java.util.concurrent.CountDownLatch(1)
            val done = java.util.concurrent.CountDownLatch(2)
            listOf(one, other).forEach { entries ->
                Thread {
                    start.await()
                    ExploreArtworkCache.write(file, entries, now = 1_000)
                    done.countDown()
                }.start()
            }
            start.countDown()
            done.await(10, java.util.concurrent.TimeUnit.SECONDS)

            val read = ExploreArtworkCache.read(file, now = 1_000)

            assertEquals(12, read.size)
            assertEquals("https://example.test/a1.jpg", read["US:category:a1"])
            assertEquals("https://example.test/b6.jpg", read["US:category:b6"])
        } finally {
            file.delete()
        }
    }
}
