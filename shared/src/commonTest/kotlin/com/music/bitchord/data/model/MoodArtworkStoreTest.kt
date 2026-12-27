package com.music.bitchord.data.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MoodArtworkStoreTest {

    @Test
    fun aRoundTripKeepsEveryCoverAndItsTime() {
        val entries = mapOf(
            "FEmusic_moods_and_genres_category:chill|" to MoodArtworkEntry("https://example.test/chill.jpg", 1_700_000_000_000),
            "FEmusic_moods_and_genres_category:sad|params" to MoodArtworkEntry("", 1_700_000_000_001),
        )

        assertEquals(entries, MoodArtworkStore.decode(MoodArtworkStore.encode(entries)))
    }

    @Test
    fun anUnreadableFileIsAnEmptyCacheNotACrash() {
        assertEquals(emptyMap(), MoodArtworkStore.decode(""))
        assertEquals(emptyMap(), MoodArtworkStore.decode("not json"))
        assertEquals(emptyMap(), MoodArtworkStore.decode("""{"a":{"url":1}}"""))
    }

    @Test
    fun aCoverWithNoUrlIsRememberedAsAMiss() {
        // A category with no playlists behind it has no cover, and asking again
        // on every visit is exactly the cost this file exists to remove.
        val entries = mapOf("x|" to MoodArtworkEntry("", 5L))

        val back = MoodArtworkStore.decode(MoodArtworkStore.encode(entries))

        assertTrue(back.getValue("x|").url.isEmpty())
        assertEquals(5L, back.getValue("x|").at)
    }
}
