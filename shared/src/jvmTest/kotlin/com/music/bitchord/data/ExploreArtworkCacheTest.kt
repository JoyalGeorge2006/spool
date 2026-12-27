package com.music.bitchord.data

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Explore's covers are kept so a second visit asks for nothing. See
 * [ExploreArtworkCache].
 */
class ExploreArtworkCacheTest {

    private fun tempFile() = Files.createTempFile("explore-artwork", ".json").toFile().also { it.delete() }

    @Test
    fun roundTripsTheCoversItWasGiven() {
        val file = tempFile()
        try {
            ExploreArtworkCache.write(
                file,
                mapOf(
                    ExploreArtworkCache.key("IN", "FEmusic_moods_and_genres_category", "abc") to "https://example.test/a.jpg",
                    ExploreArtworkCache.key("IN", "FEmusic_new_releases", null) to "https://example.test/b.jpg",
                ),
            )

            val read = ExploreArtworkCache.read(file)

            assertEquals(2, read.size)
            assertEquals(
                "https://example.test/a.jpg",
                read[ExploreArtworkCache.key("IN", "FEmusic_moods_and_genres_category", "abc")],
            )
            assertEquals("https://example.test/b.jpg", read[ExploreArtworkCache.key("IN", "FEmusic_new_releases", null)])
        } finally {
            file.delete()
        }
    }

    @Test
    fun sameCategoryInAnotherCountryIsAnotherAnswer() {
        val file = tempFile()
        try {
            val inIndia = ExploreArtworkCache.key("IN", "FEmusic_moods_and_genres_category", "abc")
            val inTheStates = ExploreArtworkCache.key("US", "FEmusic_moods_and_genres_category", "abc")
            ExploreArtworkCache.write(file, mapOf(inIndia to "https://example.test/in.jpg"))

            val read = ExploreArtworkCache.read(file)

            assertEquals("https://example.test/in.jpg", read[inIndia])
            assertEquals(null, read[inTheStates])
        } finally {
            file.delete()
        }
    }

    @Test
    fun aFileThatIsNotACacheReadsAsNothing() {
        val file = tempFile()
        try {
            file.writeText("not json at all")
            assertTrue(ExploreArtworkCache.read(file).isEmpty())
        } finally {
            file.delete()
        }
    }

    @Test
    fun keepsTheNewestEntriesWhenThereAreTooMany() {
        val file = tempFile()
        try {
            val many = (1..(ExploreArtworkCache.MAX_ENTRIES + 20)).associate { index ->
                "IN:category:$index" to "https://example.test/$index.jpg"
            }

            ExploreArtworkCache.write(file, many)
            val read = ExploreArtworkCache.read(file)

            assertEquals(ExploreArtworkCache.MAX_ENTRIES, read.size)
            assertEquals(null, read["IN:category:1"])
            assertEquals(
                "https://example.test/${ExploreArtworkCache.MAX_ENTRIES + 20}.jpg",
                read["IN:category:${ExploreArtworkCache.MAX_ENTRIES + 20}"],
            )
        } finally {
            file.delete()
        }
    }

    @Test
    fun writingNothingLeavesAnExistingCacheAlone() {
        val file = tempFile()
        try {
            ExploreArtworkCache.write(file, mapOf("IN:x:" to "https://example.test/a.jpg"))
            ExploreArtworkCache.write(file, emptyMap())

            assertEquals(1, ExploreArtworkCache.read(file).size)
        } finally {
            file.delete()
        }
    }

    @Test
    fun aSmallerWriteKeepsTheCoversTheFileAlreadyHad() {
        val file = tempFile()
        try {
            // A session that resolved a whole screen.
            val first = (1..12).associate { "US:category:$it" to "https://example.test/$it.jpg" }
            ExploreArtworkCache.write(file, first)

            // A later session that has resolved one cover so far, and writes
            // before it has read. This used to leave a one-entry file.
            ExploreArtworkCache.write(file, mapOf("US:category:99" to "https://example.test/99.jpg"))

            val read = ExploreArtworkCache.read(file)

            assertEquals(13, read.size)
            (1..12).forEach { index ->
                assertEquals("https://example.test/$index.jpg", read["US:category:$index"])
            }
            assertEquals("https://example.test/99.jpg", read["US:category:99"])
        } finally {
            file.delete()
        }
    }

    @Test
    fun aNewerCoverReplacesTheOneTheFileHad() {
        val file = tempFile()
        try {
            ExploreArtworkCache.write(file, mapOf("US:category:1" to "https://example.test/old.jpg"))
            ExploreArtworkCache.write(file, mapOf("US:category:1" to "https://example.test/new.jpg"))

            assertEquals("https://example.test/new.jpg", ExploreArtworkCache.read(file)["US:category:1"])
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
                    ExploreArtworkCache.write(file, entries)
                    done.countDown()
                }.start()
            }
            start.countDown()
            done.await(10, java.util.concurrent.TimeUnit.SECONDS)

            val read = ExploreArtworkCache.read(file)

            assertEquals(12, read.size)
            assertEquals("https://example.test/a1.jpg", read["US:category:a1"])
            assertEquals("https://example.test/b6.jpg", read["US:category:b6"])
        } finally {
            file.delete()
        }
    }

    @Test
    fun aCorruptFileIsWrittenOverRatherThanFailingTheWrite() {
        val file = tempFile()
        try {
            file.writeText("not json at all")
            ExploreArtworkCache.write(file, mapOf("US:category:1" to "https://example.test/1.jpg"))

            assertEquals(mapOf("US:category:1" to "https://example.test/1.jpg"), ExploreArtworkCache.read(file))
        } finally {
            file.delete()
        }
    }

    @Test
    fun aWriteLeavesNoTempFilesBehind() {
        val dir = Files.createTempDirectory("explore-artwork-dir").toFile()
        try {
            val file = File(dir, "explore_artwork_v1.json")
            ExploreArtworkCache.write(file, mapOf("US:category:1" to "https://example.test/1.jpg"))

            assertEquals(listOf("explore_artwork_v1.json"), dir.list()?.sorted())
        } finally {
            dir.deleteRecursively()
        }
    }
}
