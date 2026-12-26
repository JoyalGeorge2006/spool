package com.music.bitchord.data

import com.music.bitchord.data.innertube.InnertubeParser
import com.music.bitchord.data.model.MoodGenreSection
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The Explore list, as the app stores it between launches.
 *
 * The fixture is YouTube Music's own answer to the moods-and-genres browse,
 * captured in `web/fixtures` — so the numbers below are the real shape of the
 * page (two sections, 49 buttons) and not a stand-in.
 */
class MoodGenresStoreTest {

    private fun fixture(): String {
        var dir: File? = File(System.getProperty("user.dir"))
        while (dir != null) {
            val candidate = File(dir, "web/fixtures/innertube/browse-moods-and-genres.json")
            if (candidate.isFile) return candidate.readText()
            dir = dir.parentFile
        }
        error("fixture not found from ${System.getProperty("user.dir")}")
    }

    private fun sections(): List<MoodGenreSection> {
        val root = Json.parseToJsonElement(fixture()).jsonObject
        return InnertubeParser.parseMoodAndGenres(root)
    }

    @Test
    fun theCapturedPageIsWhatExploreDraws() {
        val sections = sections()
        assertEquals(listOf("Moods & moments", "Genres"), sections.map { it.title })
        assertEquals(49, sections.sumOf { it.items.size })
        // Every button carries the browse call it makes; a cover is resolved
        // later, one browse per button, which is why the grid only asks for
        // the cards it is showing.
        assertTrue(sections.flatMap { it.items }.all { it.browseId.isNotBlank() })
    }

    @Test
    fun aStoredListComesBackWhole() {
        val original = sections()
        val stored = MoodGenresStore.encode(original, "en-IN")
        val restored = assertNotNull(MoodGenresStore.decode(stored, "en-IN"))
        assertEquals(original, restored)
    }

    @Test
    fun aListStoredUnderAnotherLanguageIsNotReused() {
        // A button's params are language-scoped: the same category carries
        // different ones in Malayalam, and the English params answer 404.
        val stored = MoodGenresStore.encode(sections(), "en-IN")
        assertNull(MoodGenresStore.decode(stored, "ml-IN"))
        assertNotNull(MoodGenresStore.decode(stored, "en-IN"))
    }

    @Test
    fun aStoredCoverSurvivesSoTheNextLaunchShowsArt() {
        val original = sections().map { section ->
            section.copy(items = section.items.mapIndexed { index, item ->
                if (index == 0) item.copy(thumbnailUrl = "https://example.invalid/cover.jpg") else item
            })
        }
        val restored = assertNotNull(MoodGenresStore.decode(MoodGenresStore.encode(original, "en-IN"), "en-IN"))
        assertEquals("https://example.invalid/cover.jpg", restored.first().items.first().thumbnailUrl)
    }

    @Test
    fun anUnreadableFileIsNotAList() {
        assertNull(MoodGenresStore.decode("", "en-IN"))
        assertNull(MoodGenresStore.decode("{", "en-IN"))
        assertNull(MoodGenresStore.decode("[]", "en-IN"))
        // A page with no buttons in it is not one Explore can draw.
        assertNull(MoodGenresStore.decode("""{"locale":"en-IN","sections":[{"title":"Genres","items":[]}]}""", "en-IN"))
    }

    @Test
    fun theStoredListIsCheapToRead() {
        val stored = MoodGenresStore.encode(sections(), "en-IN")
        val file = File.createTempFile("explore_moods", ".json").apply { deleteOnExit() }
        file.writeText(stored)

        // Warm the JIT once so the figure is the steady state, not class loading.
        repeat(20) { MoodGenresStore.decode(file.readText(), "en-IN") }
        val runs = 50
        val started = System.nanoTime()
        repeat(runs) { MoodGenresStore.decode(file.readText(), "en-IN") }
        val perReadMs = (System.nanoTime() - started) / 1_000_000.0 / runs

        println("explore.cache bytes=${file.length()} read+decode=${"%.2f".format(perReadMs)}ms")
        assertTrue(perReadMs < 20.0, "reading the stored list took ${perReadMs}ms")
    }
}
