package com.music.bitchord.data.model

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * "Recents" is not in the Home feed — it is a second request to the history
 * page — so a feed that lands after the shelf did used to wipe it. The shelf is
 * the account's answer for the page, and losing it on every refresh, or for the
 * rest of the session when the next fetch failed, is what these cover.
 */
class HomeShelvesRecentsTest {

    private fun shelf(title: String, videoId: String = title) = HomeShelf(
        title = title,
        items = listOf(
            ShelfItem(title = title, subtitle = "", thumbnailUrl = null, videoId = videoId, browseId = null),
        ),
    )

    @Test
    fun aFeedWithoutRecentsKeepsTheShelfAlreadyOnScreen() {
        val onScreen = listOf(shelf("Recents", "v1"), shelf("Old shelf"))
        val feed = listOf(shelf("Listen again"), shelf("New releases"))

        val merged = feed.withRecentsKeptFrom(onScreen, "Recents")

        assertEquals(listOf("Recents", "Listen again", "New releases"), merged.map { it.title })
        assertEquals("v1", merged.first().items.single().videoId)
    }

    @Test
    fun aFeedCarryingItsOwnRecentsWins() {
        val onScreen = listOf(shelf("Recents", "old"))
        val feed = listOf(shelf("Recents", "new"), shelf("Listen again"))

        val merged = feed.withRecentsKeptFrom(onScreen, "Recents")

        assertEquals(listOf("Recents", "Listen again"), merged.map { it.title })
        assertEquals("new", merged.first().items.single().videoId)
    }

    @Test
    fun nothingOnScreenLeavesTheFeedAsItIs() {
        val feed = listOf(shelf("Listen again"))

        assertEquals(feed, feed.withRecentsKeptFrom(emptyList(), "Recents"))
    }

    @Test
    fun theHeadingIsMatchedHoweverItIsCased() {
        val onScreen = listOf(shelf("recents", "v1"))

        val merged = listOf(shelf("Listen again")).withRecentsKeptFrom(onScreen, "Recents")

        assertEquals(listOf("recents", "Listen again"), merged.map { it.title })
    }
}
