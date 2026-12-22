package com.music.bitchord.data

import com.music.bitchord.data.model.TopPick
import com.music.bitchord.data.model.TopPickKind
import com.music.bitchord.data.model.TopPickMood
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A mood tile draws its own artwork, so preparing its station bought nothing
 * that was ever drawn — and it was the most expensive tile on the row to
 * prepare: a mood category page (one to three megabytes of JSON) plus three
 * playlist queues per tile. See [prepareStations].
 */
class TopPicksMoodPrewarmTest {

    @Test
    fun moodTilesAreNeverPrepared() = runBlocking {
        val moods = listOf(TopPickMood.FOCUS, TopPickMood.CHILL, TopPickMood.PARTY)
            .map { mood -> TopPick(kind = TopPickKind.MOOD, mood = mood) }
        var published = 0

        val prepared = TopPicks.prepareStations(moods, onProgress = { published++ })

        assertEquals(moods.size, prepared.size)
        assertTrue(
            prepared.all { it.preparedSongs.isEmpty() && it.images.isEmpty() },
            "a mood tile must come back exactly as it went in",
        )
        assertEquals(0, published, "nothing changed, so the row must not be republished")
    }
}
