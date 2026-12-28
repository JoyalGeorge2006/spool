package com.music.bitchord.data

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The artist pages kept between builds. See [ArtistPageCache].
 */
class ArtistPageCacheTest {

    private fun cacheFile(): File =
        Files.createTempDirectory("artist-pages").toFile().let { File(it, "artist_pages_v1.json") }

    private val now = 1_700_000_000_000L

    @Test
    fun aPageThatWasStoredComesBack() {
        val file = cacheFile()
        ArtistPageCache.attach(file)
        ArtistPageCache.setListener("account-a")

        ArtistPageCache.store("UC1", """{"page":"one"}""", now = now)

        assertEquals("""{"page":"one"}""", ArtistPageCache.raw("UC1", now = now + 1000))
    }

    @Test
    fun aPageIsKeptForThreeDays() {
        val file = cacheFile()
        ArtistPageCache.attach(file)
        ArtistPageCache.setListener("account-a")
        ArtistPageCache.store("UC1", "{}", now = now)

        assertEquals("{}", ArtistPageCache.raw("UC1", now = now + 2 * 24 * 60 * 60 * 1000L))
        assertNull(ArtistPageCache.raw("UC1", now = now + 3 * 24 * 60 * 60 * 1000L))
    }

    @Test
    fun aPageOlderThanItsLifetimeIsNotServed() {
        val file = cacheFile()
        ArtistPageCache.attach(file)
        ArtistPageCache.setListener("account-a")
        ArtistPageCache.store("UC1", "{}", now = now)

        assertNull(ArtistPageCache.raw("UC1", now = now + ArtistPageCache.TTL_MS))
    }

    @Test
    fun anotherAccountsPagesAreNotOurs() {
        val file = cacheFile()
        ArtistPageCache.attach(file)
        ArtistPageCache.setListener("account-a")
        ArtistPageCache.store("UC1", "{}", now = now)

        ArtistPageCache.setListener("account-b")

        assertNull(ArtistPageCache.raw("UC1", now = now + 1000))
    }

    @Test
    fun storingAPageAgainReplacesItRatherThanDuplicatingIt() {
        val file = cacheFile()
        ArtistPageCache.attach(file)
        ArtistPageCache.setListener("account-a")
        ArtistPageCache.store("UC1", """{"v":1}""", now = now)
        ArtistPageCache.store("UC1", """{"v":2}""", now = now + 10)

        assertEquals("""{"v":2}""", ArtistPageCache.raw("UC1", now = now + 20))
    }

    @Test
    fun aCorruptFileIsACacheThatIsNotThere() {
        val file = cacheFile()
        file.writeText("not json at all")
        ArtistPageCache.attach(file)
        ArtistPageCache.setListener("account-a")

        assertNull(ArtistPageCache.raw("UC1", now = now))

        // And it can be written over rather than failing the write.
        ArtistPageCache.store("UC1", """{"ok":true}""", now = now)
        assertEquals("""{"ok":true}""", ArtistPageCache.raw("UC1", now = now + 1))
    }

    @Test
    fun theOldestPagesAreDroppedPastTheCap() {
        val file = cacheFile()
        ArtistPageCache.attach(file)
        ArtistPageCache.setListener("account-a")
        repeat(ArtistPageCache.MAX_ENTRIES + 5) { index ->
            ArtistPageCache.store("UC$index", """{"i":$index}""", now = now + index)
        }

        assertNull(ArtistPageCache.raw("UC0", now = now + 100))
        assertEquals(
            """{"i":${ArtistPageCache.MAX_ENTRIES + 4}}""",
            ArtistPageCache.raw("UC${ArtistPageCache.MAX_ENTRIES + 4}", now = now + 100),
        )
        assertTrue(file.length() > 0)
    }

    @Test
    fun everyLookUpSaysWhetherItCameOffDisk() {
        val file = cacheFile()
        ArtistPageCache.attach(file)
        ArtistPageCache.setListener("account-a")
        ArtistPageCache.store("UC1", """{"v":1}""", now = now)

        assertEquals("""{"v":1}""", ArtistPageCache.raw("UC1", now = now + 1))
        assertEquals(ArtistPageCache.HIT, ArtistPageCache.outcomeFor("UC1"))

        assertNull(ArtistPageCache.raw("UC2", now = now + 1))
        assertEquals(ArtistPageCache.MISS_ABSENT, ArtistPageCache.outcomeFor("UC2"))

        assertNull(ArtistPageCache.raw("UC1", now = now + ArtistPageCache.TTL_MS))
        assertEquals(ArtistPageCache.MISS_EXPIRED, ArtistPageCache.outcomeFor("UC1"))
    }

    @Test
    fun theCountsSayHowManyPagesCameOffDisk() {
        val file = cacheFile()
        ArtistPageCache.attach(file)
        ArtistPageCache.setListener("account-a")
        val before = ArtistPageCache.counts()

        ArtistPageCache.store("UC1", """{"v":1}""", now = now)
        ArtistPageCache.raw("UC1", now = now + 1)
        ArtistPageCache.raw("UC9", now = now + 1)

        val after = ArtistPageCache.counts()
        assertEquals(1, after.hits - before.hits)
        assertEquals(1, after.misses - before.misses)
    }

    @Test
    fun aSwitchedLaunchReadsNothingButStillWrites() {
        val file = cacheFile()
        ArtistPageCache.attach(file)
        ArtistPageCache.setListener("account-a")
        ArtistPageCache.store("UC1", """{"v":1}""", now = now)

        try {
            ArtistPageCache.bypassReads(true)
            assertNull(ArtistPageCache.raw("UC1", now = now + 1))
            assertEquals(ArtistPageCache.MISS_BYPASSED, ArtistPageCache.outcomeFor("UC1"))
            // The write still lands, so the next normal launch reads it.
            ArtistPageCache.store("UC2", """{"v":2}""", now = now + 2)
        } finally {
            ArtistPageCache.bypassReads(false)
        }

        assertEquals("""{"v":2}""", ArtistPageCache.raw("UC2", now = now + 3))
    }
}
