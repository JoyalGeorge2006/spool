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

    /**
     * Joyal, 2026-12-25: Jump back in goes below the row that leads the feed.
     *
     * The reason is load time, not taste. A row's covers are requested by the
     * cards that draw them, and those exist only once the row is composed — so
     * leading Home means being looked at while still filling in, and sitting
     * below the lead means loading while the listener reads the row above.
     */
    @Test
    fun recentsLeadsNoLongerItSitsBelowTheLead() {
        val feed = listOf(shelf("Recents", "v1"), shelf("Song mixes"), shelf("Listen again"))

        val ordered = feed.jumpBackInBelowTheLead("Recents")

        assertEquals(listOf("Song mixes", "Recents", "Listen again"), ordered.map { it.title })
        assertEquals("v1", ordered[1].items.single().videoId)
    }

    @Test
    fun recentsAlreadyBelowTheLeadIsLeftAlone() {
        val feed = listOf(shelf("Song mixes"), shelf("Recents"), shelf("Listen again"))
        assertEquals(feed, feed.jumpBackInBelowTheLead("Recents"))
    }

    @Test
    fun aFeedWithoutRecentsIsLeftAlone() {
        val feed = listOf(shelf("Song mixes"), shelf("Listen again"))
        assertEquals(feed, feed.jumpBackInBelowTheLead("Recents"))
    }

    @Test
    fun aFeedWithOneShelfIsLeftAlone() {
        val feed = listOf(shelf("Recents"))
        assertEquals(feed, feed.jumpBackInBelowTheLead("Recents"))
    }

    @Test
    fun recentsFromAnywhereElseMovesToJustBelowTheLead() {
        val feed = listOf(shelf("Song mixes"), shelf("Listen again"), shelf("Recents", "v1"))

        val ordered = feed.jumpBackInBelowTheLead("Recents")

        assertEquals(listOf("Song mixes", "Recents", "Listen again"), ordered.map { it.title })
    }
}
