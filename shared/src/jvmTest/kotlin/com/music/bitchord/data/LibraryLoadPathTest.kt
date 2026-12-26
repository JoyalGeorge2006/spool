package com.music.bitchord.data

import com.music.bitchord.data.innertube.Innertube
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/**
 * How long the Library tab waits before it can draw anything, measured on the
 * code the app runs.
 *
 * A phone is not available to this check, so the round trip is: the real
 * [YtMusicRepository] against the real parsers, with the network replaced by a
 * mock that answers every browse and continuation with a page of cards after a
 * fixed delay. The number this prints is the number of round trips the page
 * waits behind, multiplied by that delay — which is exactly the thing a slow
 * Library tab is made of. The delay stands in for a mobile round trip to
 * YouTube Music; the request count is the app's own.
 *
 * Every feed is ten pages deep here, which is [YtMusicRepository.MAX_PAGES] and
 * what a library that has been used for a year looks like: one page per feed is
 * not the interesting case.
 */
class LibraryLoadPathTest {

    private val requests = AtomicInteger()
    private val chains = AtomicInteger()
    private var client: HttpClient? = null
    private var oldTransport: HttpClient? = null
    private var oldCookie: String? = null

    @Before
    fun session() {
        oldTransport = Innertube.activeTransportForTests
        oldCookie = Innertube.cookie
        Innertube.cookie = "SAPISID=library-perf-fixture"
        Innertube.adoptSessionScope("page-perf", "sync-perf", "0", "fixture-visitor", "fixture-version", true)
        Innertube.selectChannel("page-perf", "sync-perf", "0")
        LikeState.clear()
        requests.set(0)
        chains.set(0)
        client = HttpClient(MockEngine { request ->
            val token = request.url.parameters["ctoken"]
            requests.incrementAndGet()
            // Stands in for the network, not for the app's own work: the parse
            // that follows each of these responses is real.
            delay(LATENCY_MS)
            val body = if (token == null) {
                page(chains.incrementAndGet(), 1)
            } else {
                val parts = token.split("-")
                val chain = parts.firstOrNull()?.removePrefix("t")?.toIntOrNull() ?: 1
                val index = parts.getOrNull(1)?.toIntOrNull() ?: PAGES
                page(chain, index + 1)
            }
            respond(body, headers = headersOf(HttpHeaders.ContentType, "application/json"))
        }) {
            install(ContentNegotiation) { json() }
        }
        Innertube.activeTransportForTests = client
    }

    @After
    fun restore() {
        Innertube.activeTransportForTests = oldTransport
        Innertube.cookie = oldCookie
        client?.close()
        LikeState.clear()
    }

    /**
     * The first frame's measurement: what the tab waits for before it has
     * shelves to draw, and how many requests that took.
     */
    @Test
    fun timeToFirstContent() = runBlocking {
        val started = System.nanoTime()
        val page = YtMusicRepository.library().getOrThrow()
        val elapsed = (System.nanoTime() - started) / 1_000_000
        val atFirstContent = requests.get()
        println(
            "LIBRARY_PERF first_content_ms=$elapsed requests=$atFirstContent " +
                "shelves=${page.shelves.size} cards=${page.shelves.sumOf { it.items.size }} " +
                "liked=${page.likedSongs.size} latency_ms=$LATENCY_MS pages_per_feed=$PAGES",
        )
        assertTrue("the tab has to be able to draw something", page.shelves.isNotEmpty())
        assertTrue("the first page of Liked Music seeds the like state", page.likedSongs.isNotEmpty())
    }

    /**
     * The whole page, which is what "Show all" reads: the later pages of every
     * feed and the tracks added to the library, on top of the first frame.
     */
    @Test
    fun timeToWholeLibrary() = runBlocking {
        val started = System.nanoTime()
        val first = YtMusicRepository.library().getOrThrow()
        val firstMs = (System.nanoTime() - started) / 1_000_000
        val atFirstContent = requests.get()
        val full = YtMusicRepository.libraryRest(first).getOrThrow()
        val fullMs = (System.nanoTime() - started) / 1_000_000
        val cardsFirst = first.shelves.sumOf { it.items.size }
        val cardsFull = full.shelves.sumOf { it.items.size }
        println(
            "LIBRARY_PERF first_content_ms=$firstMs whole_page_ms=$fullMs " +
                "requests_first=$atFirstContent requests_total=${requests.get()} " +
                "cards_first=$cardsFirst cards_full=$cardsFull songs_full=${full.librarySongs.size}",
        )
        assertTrue("the first frame carries no track list", first.librarySongs.isEmpty())
        assertTrue("the whole page has more cards than the first frame", cardsFull > cardsFirst)
        assertTrue("the tracks added to the library arrive with the rest", full.librarySongs.isNotEmpty())
    }

    /**
     * One page of a saved-collection feed: cards, the tracks a Liked Music page
     * would carry, and the token for the page after it until the feed is
     * [PAGES] deep.
     */
    private fun page(chain: Int, index: Int): String {
        val cards = (1..CARDS_PER_PAGE).joinToString(",") { i ->
            """{"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"Card $chain-$index-$i"}]}""" +
                ""","subtitle":{"runs":[{"text":"Album"}]}""" +
                ""","navigationEndpoint":{"browseEndpoint":{"browseId":"MPRE$chain-$index-$i"}}""" +
                ""","thumbnailRenderer":{"musicThumbnailRenderer":{"thumbnail":{"thumbnails":""" +
                """[{"url":"https://img.test/$chain/$index/$i.jpg","width":120,"height":120}]}}}}}"""
        }
        val songs = (1..SONGS_PER_PAGE).joinToString(",") { i ->
            """{"musicResponsiveListItemRenderer":{"playlistItemData":{"videoId":"vid$chain-$index-$i"},""" +
                """"flexColumns":[""" +
                """{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Song $chain-$index-$i"}]}}},""" +
                """{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Artist"}]}}}]}}"""
        }
        val continuation = if (index >= PAGES) {
            ""
        } else {
            ",{\"continuationItemRenderer\":{\"continuationEndpoint\":{\"continuationCommand\":" +
                "{\"token\":\"t$chain-$index\"}}}}"
        }
        return "{\"contents\":[$cards,$songs$continuation]}"
    }

    private companion object {
        /** A mobile round trip to YouTube Music, in milliseconds. */
        const val LATENCY_MS = 120L

        /** [YtMusicRepository.MAX_PAGES]: how deep one feed can page. */
        const val PAGES = 10

        const val CARDS_PER_PAGE = 25
        const val SONGS_PER_PAGE = 5
    }
}
