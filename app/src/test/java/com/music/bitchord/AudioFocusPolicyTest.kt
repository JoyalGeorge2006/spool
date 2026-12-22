package com.music.bitchord

import com.music.bitchord.playback.AudioFocusPolicy
import com.music.bitchord.playback.FocusDecision
import com.music.bitchord.playback.FocusEvent
import com.music.bitchord.playback.FocusTransport
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The four things a phone can do to the audio, and what this app does back.
 *
 * A notification that only wants to be heard over the music must duck it and
 * bring it back. A call must pause it and start it again. Another app taking
 * the audio outright must pause it and leave it paused. And a pause the
 * listener asked for must survive any of them.
 */
class AudioFocusPolicyTest {

    private fun decision(duck: Boolean?, transport: FocusTransport) = FocusDecision(duck, transport)

    @Test
    fun aNotificationDucksAndTheMusicComesBack() {
        val policy = AudioFocusPolicy()
        // Mid-playback, a notification's sound asks to be heard over it.
        assertEquals(
            decision(duck = true, transport = FocusTransport.NONE),
            policy.onFocusChange(FocusEvent.TRANSIENT_CAN_DUCK, playing = true),
        )
        // It ends, and the volume comes back up without touching the transport.
        assertEquals(
            decision(duck = false, transport = FocusTransport.NONE),
            policy.onFocusChange(FocusEvent.GAIN, playing = true),
        )
    }

    @Test
    fun aCallPausesAndPlaybackResumes() {
        val policy = AudioFocusPolicy()
        assertEquals(
            decision(duck = null, transport = FocusTransport.PAUSE),
            policy.onFocusChange(FocusEvent.TRANSIENT, playing = true),
        )
        assertEquals(
            decision(duck = null, transport = FocusTransport.RESUME),
            policy.onFocusChange(FocusEvent.GAIN, playing = false),
        )
    }

    @Test
    fun aPermanentLossStaysPaused() {
        val policy = AudioFocusPolicy()
        assertEquals(
            decision(duck = null, transport = FocusTransport.PAUSE),
            policy.onFocusChange(FocusEvent.LOSS, playing = true),
        )
        // The other app is still using the audio. A regain arriving later must
        // not start the music under it.
        assertEquals(
            decision(duck = null, transport = FocusTransport.NONE),
            policy.onFocusChange(FocusEvent.GAIN, playing = false),
        )
    }

    @Test
    fun aPauseTheListenerAskedForSurvivesARegain() {
        val policy = AudioFocusPolicy()
        policy.onPausedByListener()
        assertEquals(
            decision(duck = null, transport = FocusTransport.NONE),
            policy.onFocusChange(FocusEvent.GAIN, playing = false),
        )
    }

    @Test
    fun aPauseTakenForAFocusLossIsNotUndoneByTheListenerPausingToo() {
        val policy = AudioFocusPolicy()
        policy.onFocusChange(FocusEvent.TRANSIENT, playing = true)
        // The listener pressed pause while the call was still up.
        policy.onPausedByListener()
        assertEquals(
            decision(duck = null, transport = FocusTransport.NONE),
            policy.onFocusChange(FocusEvent.GAIN, playing = false),
        )
    }

    @Test
    fun aDuckWhileAlreadyPausedDoesNothing() {
        val policy = AudioFocusPolicy()
        assertEquals(
            decision(duck = null, transport = FocusTransport.NONE),
            policy.onFocusChange(FocusEvent.TRANSIENT_CAN_DUCK, playing = false),
        )
    }

    @Test
    fun aDuckThatArrivesTwiceIsDuckedOnce() {
        val policy = AudioFocusPolicy()
        policy.onFocusChange(FocusEvent.TRANSIENT_CAN_DUCK, playing = true)
        assertEquals(
            decision(duck = null, transport = FocusTransport.NONE),
            policy.onFocusChange(FocusEvent.TRANSIENT_CAN_DUCK, playing = true),
        )
    }

    @Test
    fun aLossWhileDuckedComesBackUpAndPauses() {
        val policy = AudioFocusPolicy()
        policy.onFocusChange(FocusEvent.TRANSIENT_CAN_DUCK, playing = true)
        assertEquals(
            decision(duck = false, transport = FocusTransport.PAUSE),
            policy.onFocusChange(FocusEvent.LOSS, playing = true),
        )
    }
}
