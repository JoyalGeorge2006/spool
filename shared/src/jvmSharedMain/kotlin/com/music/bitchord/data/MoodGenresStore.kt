package com.music.bitchord.data

import com.music.bitchord.data.model.MoodGenre
import com.music.bitchord.data.model.MoodGenreSection
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The Explore category list, kept between launches.
 *
 * Explore's grid is one small browse — 49 buttons in a 54 KB response — and the
 * set of moods and genres behind it changes about as often as YouTube Music
 * adds a genre: weeks, not minutes. Fetching it again on every launch is what
 * leaves the tab on its skeleton for the length of a round trip, so the last
 * list is written here and painted first, with the request that refreshes it
 * running behind the paint.
 *
 * Only what the grid draws is stored: the button's label, the browse call it
 * makes, the stripe colour YouTube gave it, and the cover already resolved for
 * it — so a launch after a warm one shows the artwork too, without asking for
 * it again.
 *
 * The locale the list was fetched under is stored with it, because a button's
 * `params` are not portable: the same category carries different ones for
 * English and Malayalam (25 of 39 buttons move), and a request made with the
 * other language's params answers 404. A stored list read under a different
 * language is therefore no list at all, and decoding returns null so the tab
 * fetches instead of painting cards whose taps would fail.
 *
 * Decoding is deliberately forgiving. A file written by an older build, or a
 * half-written one from a launch that died, decodes to null and the caller
 * fetches instead: a cache is never allowed to be the reason Explore breaks.
 */
object MoodGenresStore {

    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class StoredItem(
        val title: String,
        val browseId: String,
        val params: String? = null,
        val thumbnailUrl: String? = null,
        val stripeColor: Long? = null,
    )

    @Serializable
    private data class StoredSection(
        val title: String,
        val items: List<StoredItem> = emptyList(),
    )

    @Serializable
    private data class StoredPage(
        val locale: String,
        val sections: List<StoredSection> = emptyList(),
    )

    /** The list as the one line of JSON the file holds. */
    fun encode(sections: List<MoodGenreSection>, locale: String): String =
        json.encodeToString(
            pageSerializer,
            StoredPage(
                locale = locale,
                sections = sections.map { section ->
                    StoredSection(
                        title = section.title,
                        items = section.items.map { item ->
                            StoredItem(
                                title = item.title,
                                browseId = item.browseId,
                                params = item.params,
                                thumbnailUrl = item.thumbnailUrl,
                                stripeColor = item.stripeColor,
                            )
                        },
                    )
                },
            ),
        )

    /**
     * The stored list, or null when the text is not one this build can read or
     * was fetched under a different [locale].
     */
    fun decode(text: String, locale: String): List<MoodGenreSection>? = runCatching {
        json.decodeFromString(pageSerializer, text)
            .takeIf { it.locale == locale }
            ?.sections
            ?.filter { it.items.isNotEmpty() }
            ?.map { section ->
                MoodGenreSection(
                    title = section.title,
                    items = section.items.map { item ->
                        MoodGenre(
                            title = item.title,
                            browseId = item.browseId,
                            params = item.params,
                            thumbnailUrl = item.thumbnailUrl,
                            stripeColor = item.stripeColor,
                        )
                    },
                )
            }
            ?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    private val pageSerializer = StoredPage.serializer()
}
