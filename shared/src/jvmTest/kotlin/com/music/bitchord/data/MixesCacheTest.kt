package com.music.bitchord.data

import com.music.bitchord.data.model.KeyedMix
import com.music.bitchord.data.model.ShelfItem
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The Radio page painted on open is last session's, so it has to be this
 * listener's and it has to still be worth showing. See [MixesCache].
 */
class MixesCacheTest {

    private fun mix(title: String, english: String = title) = KeyedMix(
        item = ShelfItem(title, "subtitle", "https://example.test/a.jpg", null, "browse-$title"),
        englishTitle = english,
    )

    private fun tempFile() = Files.createTempFile("mixes", ".json").toFile().also { it.delete() }

    @Test
    fun roundTripsThePageForTheSameListener() {
        val file = tempFile()
        try {
            MixesCache.write(file, "listener-a", listOf(mix("Discover Mix"), mix("Chill Mix 2", "Chill Mix 2")))

            val read = MixesCache.read(file, "listener-a")

            assertEquals(2, read?.size)
            assertEquals("Discover Mix", read?.first()?.item?.title)
            assertEquals("browse-Discover Mix", read?.first()?.item?.browseId)
            assertEquals("https://example.test/a.jpg", read?.first()?.item?.thumbnailUrl)
            assertEquals("Chill Mix 2", read?.last()?.englishTitle)
        } finally {
            file.delete()
        }
    }

    @Test
    fun anotherListenersPageIsNotOurs() {
        val file = tempFile()
        try {
            MixesCache.write(file, "listener-a", listOf(mix("Mine")))

            assertNull(MixesCache.read(file, "listener-b"))
        } finally {
            file.delete()
        }
    }

    @Test
    fun aStoredPageGoesStale() {
        val file = tempFile()
        try {
            MixesCache.write(file, "a", listOf(mix("Old")))

            assertNull(MixesCache.read(file, "a", maxAgeMs = -1))
        } finally {
            file.delete()
        }
    }

    @Test
    fun anEmptyPageIsNotStored() {
        val file = tempFile()
        try {
            MixesCache.write(file, "a", emptyList())

            assertNull(MixesCache.read(file, "a"))
        } finally {
            file.delete()
        }
    }

    @Test
    fun aMissingFileIsNotAPage() {
        assertNull(MixesCache.read(tempFile(), "a"))
    }

    @Test
    fun aCorruptFileIsNotAPage() {
        val file = tempFile()
        try {
            file.writeText("{ this is not json")

            assertNull(MixesCache.read(file, "a"))
        } finally {
            file.delete()
        }
    }
}
