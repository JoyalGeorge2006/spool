package com.music.bitchord.playback

/**
 * What the phone's audio focus did, as far as this app cares.
 *
 * Android's own constants are mapped onto these in the service, so the rules
 * below can be read, and tested, without a phone.
 */
enum class FocusEvent { GAIN, TRANSIENT, TRANSIENT_CAN_DUCK, LOSS, OTHER }

/** What to do with the transport. */
enum class FocusTransport { NONE, PAUSE, RESUME }

/**
 * What a `playWhenReady = false` callback means.
 *
 * [FOCUS] is a pause this app took for the audio, and one it may undo; [LISTENER]
 * is a pause someone asked for, and one it may not.
 */
enum class PauseCause { LISTENER, FOCUS }

/**
 * What to do about one focus event.
 *
 * [duck] is null when ducking should be left as it is, true to duck, false to
 * come back up. It is separate from [transport] because a regain both brings
 * the volume back and, in the transient case, starts the player again.
 */
data class FocusDecision(val duck: Boolean?, val transport: FocusTransport)

/**
 * The rules for another app taking the audio.
 *
 * This app used to leave all of it to Media3: the player asked for focus
 * itself and paused on its own terms. That is one line of code, and it has one
 * hole. Media3 resumes after a *transient* loss only if nothing has changed
 * the player's `playWhenReady` in the meantime, and it never resumes after a
 * permanent loss at all. A listener's report that music stops when a
 * notification arrives and never comes back is exactly what those two rules
 * produce, and there is no log line anywhere that says which one happened.
 *
 * So the request is ours now, and so is the decision: duck for a sound that
 * only wants to be heard over the music, pause for one that wants the audio to
 * itself, come back when it is done, and stay paused when another app has
 * taken the audio outright, because that is what the listener's own play
 * button is for.
 *
 * The distinction that matters most is [pausedForFocus]: a pause this class
 * asked for is a pause it may undo. A pause the listener asked for is not, and
 * a regain arriving afterwards must leave it alone.
 */
class AudioFocusPolicy {
    private var ducked = false
    private var pausedForFocus = false

    /** Set when this policy has just asked the transport to pause. */
    private var pauseIssued = false

    /** The listener, or the app on their behalf, paused. Nothing here may undo that. */
    fun onPausedByListener() {
        ducked = false
        pausedForFocus = false
        pauseIssued = false
    }

    /**
     * What a pause callback means.
     *
     * The service applies a [FocusTransport.PAUSE] itself, and that pause comes
     * back through the player's own callback with nothing to say where it came
     * from — it is indistinguishable from the listener's unless this policy
     * remembers it asked. Reading it as the listener's is what made a call pause
     * the music and never resume: the very pause the policy had requested
     * cleared the intent to resume.
     */
    fun onPauseCallback(fromFocusLoss: Boolean): PauseCause {
        if (pauseIssued) {
            pauseIssued = false
            return PauseCause.FOCUS
        }
        return if (fromFocusLoss) PauseCause.FOCUS else PauseCause.LISTENER
    }

    fun onFocusChange(event: FocusEvent, playing: Boolean): FocusDecision = when (event) {
        FocusEvent.GAIN -> {
            val resume = pausedForFocus
            val unduck = ducked
            pausedForFocus = false
            ducked = false
            FocusDecision(
                duck = if (unduck) false else null,
                transport = if (resume) FocusTransport.RESUME else FocusTransport.NONE,
            )
        }
        // A sound that wants to be heard over the music, not instead of it.
        FocusEvent.TRANSIENT_CAN_DUCK ->
            if (playing && !ducked) {
                ducked = true
                FocusDecision(duck = true, transport = FocusTransport.NONE)
            } else {
                FocusDecision(duck = null, transport = FocusTransport.NONE)
            }
        // Something wants the audio for a moment: a call, a video, a voice.
        FocusEvent.TRANSIENT ->
            if (playing) {
                pausedForFocus = true
                pauseIssued = true
                FocusDecision(duck = null, transport = FocusTransport.PAUSE)
            } else {
                FocusDecision(duck = null, transport = FocusTransport.NONE)
            }
        // Taken outright. Pause, and do not come back on our own.
        FocusEvent.LOSS -> {
            val wasPlaying = playing
            val unduck = ducked
            pausedForFocus = false
            ducked = false
            FocusDecision(
                duck = if (unduck) false else null,
                transport = if (wasPlaying) FocusTransport.PAUSE else FocusTransport.NONE,
            )
        }
        FocusEvent.OTHER -> FocusDecision(duck = null, transport = FocusTransport.NONE)
    }
}
