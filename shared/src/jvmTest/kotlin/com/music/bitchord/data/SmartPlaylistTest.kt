package com.music.bitchord.data

import kotlin.test.*

class SmartPlaylistTest {
    private val now = 1_000L * SmartRule.DAY_MS
    private fun day(n: Int) = now - n * SmartRule.DAY_MS
    private fun s(id: String, plays: Int = 0, last: Int? = null, liked: Boolean = false, dl: Boolean = false, artist: String = "A") =
        SongFacts(id, "Song $id", artist, plays, last?.let { day(it) }, liked, dl)

    private val library = listOf(
        s("new1"), s("new2", liked = true),
        s("old", plays = 9, last = 90, liked = true),
        s("recent", plays = 3, last = 2),
        s("rahman", plays = 5, last = 10, artist = "A. R. Rahman", dl = true),
    )

    private fun ids(rules: List<SmartRule>, order: SmartOrder = SmartOrder.TITLE) =
        SmartPlaylists.evaluate(SmartPlaylist("x", rules, order), library, now).map { it.videoId }

    @Test fun neverPlayedFindsOnlyUnplayedSongs() = assertEquals(listOf("new1", "new2"), ids(listOf(SmartRule.NeverPlayed)))

    @Test fun allRulesMustHold() = assertEquals(listOf("new2"), ids(listOf(SmartRule.NeverPlayed, SmartRule.Liked)))

    @Test fun likedButNotPlayedForAWhile() =
        assertEquals(listOf("old"), ids(listOf(SmartRule.Liked, SmartRule.NotPlayedFor(30))))

    @Test fun playedWithinTheLastDays() = assertEquals(listOf("recent"), ids(listOf(SmartRule.PlayedWithin(7))))

    @Test fun artistMatchIgnoresCaseAndDownloadedRuleWorks() {
        assertEquals(listOf("rahman"), ids(listOf(SmartRule.ArtistContains("rahman"))))
        assertEquals(listOf("rahman"), ids(listOf(SmartRule.Downloaded)))
    }

    @Test fun noRulesMatchesNothing() = assertTrue(ids(emptyList()).isEmpty())

    @Test fun orderAndLimitApply() {
        val most = SmartPlaylists.evaluate(SmartPlaylist("x", listOf(SmartRule.MinPlays(1)), SmartOrder.MOST_PLAYED, limit = 2), library, now)
        assertEquals(listOf("old", "rahman"), most.map { it.videoId })
        val oldestFirst = SmartPlaylists.evaluate(SmartPlaylist("x", listOf(SmartRule.MinPlays(1)), SmartOrder.LEAST_RECENT), library, now)
        assertEquals("old", oldestFirst.first().videoId)
    }

    @Test fun dislikedSongsNeverAppear() {
        val out = SmartPlaylists.evaluate(SmartPlaylist("x", listOf(SmartRule.Liked)), library, now, dislikedIds = setOf("old"))
        assertEquals(listOf("new2"), out.map { it.videoId })
    }

    @Test fun rulesRoundTripAndBadPartsAreSkipped() {
        val rules = listOf(SmartRule.Liked, SmartRule.PlayedWithin(30), SmartRule.ArtistContains("a|b"))
        assertEquals(
            listOf(SmartRule.Liked, SmartRule.PlayedWithin(30), SmartRule.ArtistContains("a b")),
            SmartPlaylists.decode(SmartPlaylists.encode(rules)),
        )
        assertEquals(listOf(SmartRule.NeverPlayed), SmartPlaylists.decode("never|within:abc|zzz|plays:0|artist:"))
        assertTrue(SmartPlaylists.decode(null).isEmpty())
    }
}
