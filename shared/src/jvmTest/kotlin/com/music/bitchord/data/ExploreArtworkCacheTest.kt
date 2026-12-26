package com.music.bitchord.data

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
}
