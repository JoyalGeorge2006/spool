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
}
