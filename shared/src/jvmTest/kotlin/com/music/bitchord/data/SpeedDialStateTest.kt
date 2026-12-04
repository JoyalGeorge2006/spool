package com.music.bitchord.data

import com.music.bitchord.data.model.LikeStatus
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SpeedDialStateTest {
    @AfterTest fun reset() { LikeState.clear(); HeardTracks.clear() }

    @Test fun dislikeIsRememberedAndSavedUntilUndone() {
        var saved: Set<String> = emptySet()
        LikeState.attachDislikedStorage(emptySet()) { saved = it }
        LikeState.set("a", LikeStatus.DISLIKE)
        assertTrue(LikeState.isDisliked("a"))
        assertEquals(setOf("a"), saved)
        LikeState.set("a", LikeStatus.INDIFFERENT)
        assertFalse(LikeState.isDisliked("a"))
        assertEquals(emptySet(), saved)
    }

    @Test fun likingAfterDislikeRemovesIt() {
        LikeState.set("b", LikeStatus.DISLIKE)
        LikeState.set("b", LikeStatus.LIKE)
        assertFalse(LikeState.isDisliked("b"))
    }

    @Test fun savedDislikesLoadAtStartup() {
        LikeState.attachDislikedStorage(setOf("x", "y")) { }
        assertTrue(LikeState.isDisliked("x") && LikeState.isDisliked("y"))
    }

    @Test fun heardTracksAreKeptOnceAndSaved() {
        var saved: Set<String> = emptySet()
        HeardTracks.attachStorage(setOf("old")) { saved = it }
        HeardTracks.add("new")
        HeardTracks.add("new")
        assertEquals(setOf("old", "new"), HeardTracks.ids.value)
        assertEquals(setOf("old", "new"), saved)
    }

    @Test fun pinsToggle() {
        val key = "MOOD:FOCUS"
        val before = DialPins.keys.value.contains(key)
        DialPins.toggle(key)
        assertEquals(!before, DialPins.keys.value.contains(key))
        DialPins.toggle(key)
        assertEquals(before, DialPins.keys.value.contains(key))
    }
}
