package com.music.bitchord.ui.replay

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes as Media3AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.music.bitchord.data.TrackLog
import com.music.bitchord.data.innertube.StreamResolver
import com.music.bitchord.data.model.Song
import com.music.bitchord.download.Downloads
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The sound under the Replay: one clip per card, fading rather than cutting.
 *
 * Two players, not one, for the same reason the app's own playback has two: a
 * crossfade needs the outgoing clip still audible while the incoming one starts,
 * and one player can only hold one clip. They alternate, and whichever is not
 * playing is the one being prepared.
 *
 * Deliberately not the app's playback service. This is a different sound with a
 * different life: it owns its own transient focus request, has no media session
 * and so never appears in the notification or on a lock screen, and is released
 * the moment the story closes. Nothing here can outlive the page.
 *
 * A clip that cannot be prepared in time is silence, never a wait: the story
 * keeps its own clock and a card without a clip simply reads as a silent card.
 */
class ReplayClipPlayer(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /**
     * Two players with the app's own HTTP stack behind them.
     *
     * The stream URLs YouTube hands out are tied to the request that asked for
     * them, so the headers [StreamResolver.mediaHeadersFor] returns are part of
     * the URL's validity rather than an optimisation.
     */
    private val httpFactories: List<DefaultHttpDataSource.Factory> = List(2) {
        DefaultHttpDataSource.Factory()
            .setUserAgent(USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
    }

    private val players: List<ExoPlayer> = List(2) { index ->
        val http = httpFactories[index]
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(DefaultDataSource.Factory(context, http)),
            )
            .build()
            .apply {
                setAudioAttributes(
                    Media3AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                        .build(),
                    // The Replay has its own mute and its own ramps; letting
                    // the player handle focus as well would give the same
                    // stream two owners.
                    false,
                )
                volume = 0f
                playWhenReady = false
            }
    }

    /** Which player is audible. The other one is the one being prepared. */
    private var active = 0

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private var focusRequest: AudioFocusRequest? = null
    private var holdsFocus = false

    /** Called when the phone takes the audio away, so the story can freeze. */
    var onFocusLost: (() -> Unit)? = null

    /** Called when a clip could not be prepared, so the card can draw as silent. */
    var onSilent: ((ReplayStoryPage) -> Unit)? = null

    private var muted = false

    /** One ramp per player — see [ClipVolumes] for why not one for both. */
    private val ramps = ClipVolumes(scope)

    /** Resolutions in flight, by video id, so one card is asked for once. */
    private val preparing = HashMap<String, Job>()

    /** The clip waiting for its stream, when the card on screen could not start. */
    private val waiting = ClipWait()

    /** Resolved stream URLs, by video id: a card is prepared once, not twice. */
    private val resolved = HashMap<String, String>()

    /** The clip on the audible player, if any. */
    private var playing: ReplayClip? = null

    /**
     * Set once [release] has run. A resolution that lands after the story closed
     * would otherwise start a clip on a released player, which is a crash and
     * not a late sound.
     */
    private var released = false

    /**
     * Starts [clip], fading it up over [fadeMs].
     *
     * The clip always starts at 0:00: these are songs someone played a lot, and
     * the opening is what they would recognise.
     */
    fun play(clip: ReplayClip, fadeMs: Int) {
        if (released) return
        if (muted) {
            // Muted is not "play silently": nothing is prepared, so a muted
            // story costs no network and no battery.
            playing = clip
            waiting.clear()
            return
        }
        val url = resolved[clip.song.videoId]
        if (url == null) {
            // The normal state of the card the story opens on: resolving a
            // stream is a network round trip, so nothing has it yet. The card
            // draws as silent and the clip starts the moment the stream lands,
            // instead of the card being silent for its whole length because
            // nothing ever asked again.
            playing = clip
            waiting.expect(clip)
            prepare(clip)
            onSilent?.invoke(clip.page)
            return
        }
        if (!requestFocus()) {
            onSilent?.invoke(clip.page)
            waiting.clear()
            return
        }
        waiting.clear()
        start(clip, url, fadeMs)
    }

    /** Puts [clip] on the active player from [url] and fades it up. */
    private fun start(clip: ReplayClip, url: String, fadeMs: Int) {
        val index = active
        val next = players[index]
        next.stop()
        next.clearMediaItems()
        httpFactories[index].setDefaultRequestProperties(headersFor(url))
        next.setMediaItem(mediaItem(clip.song, url))
        next.prepare()
        next.playWhenReady = true
        ramps.snap(index, 0f) { i, value -> players[i].volume = value }
        playing = clip
        rampTo(index, 1f, fadeMs)
    }

    /**
     * Hands over to [clip] while the current one is still audible.
     *
     * The outgoing player fades down over the same window the incoming one
     * fades up, which is what makes an automatic advance sound like a mix
     * rather than two clips meeting.
     */
    fun crossfadeTo(clip: ReplayClip, fadeMs: Int) {
        if (released) return
        if (muted) {
            stop()
            playing = clip
            return
        }
        val url = resolved[clip.song.videoId]
        if (url == null) {
            // The outgoing clip fades out rather than cutting, and this one
            // starts as soon as its stream lands: a late resolution costs the
            // card its first moment, not the whole of it.
            stop(fadeMs)
            playing = clip
            waiting.expect(clip)
            prepare(clip)
            onSilent?.invoke(clip.page)
            return
        }
        // A crossfade is still sound: it needs the audio as much as a first
        // clip does, and a stop before it gave the request back.
        if (!requestFocus()) {
            stop(fadeMs)
            playing = clip
            waiting.expect(clip)
            prepare(clip)
            onSilent?.invoke(clip.page)
            return
        }
        waiting.clear()
        val outgoing = active
        val incoming = 1 - active
        val next = players[incoming]
        next.stop()
        next.clearMediaItems()
        httpFactories[incoming].setDefaultRequestProperties(headersFor(url))
        next.setMediaItem(mediaItem(clip.song, url))
        next.prepare()
        next.playWhenReady = true
        next.volume = 0f
        ramps.snap(incoming, 0f)
        ramps.crossfade(
            incoming = incoming,
            outgoing = outgoing,
            millis = fadeMs,
            set = { index, value -> players[index].volume = value },
        ) { players[outgoing].stop() }
        active = incoming
        playing = clip
    }

    /** Fades out and stops. Used on close, on a tap that leaves, and on mute. */
    fun stop(fadeMs: Int = ReplayClipFades.FADE_IN_MS) {
        if (released) return
        waiting.clear()
        rampTo(active, 0f, fadeMs, stopAtEnd = true)
        playing = null
        abandonFocus()
    }

    /**
     * Prepares [clip] so the handover has something to hand over to.
     *
     * Resolution is the slow part (a stream URL costs a network round trip), so
     * this is asked for [ReplayClipFades.PRELOAD_LEAD_MS] before the card ends
     * rather than at the boundary.
     */
    fun prepare(clip: ReplayClip) {
        val id = clip.song.videoId
        if (resolved.containsKey(id) || preparing.containsKey(id)) return
        preparing[id] = scope.launch {
            try {
                // A downloaded song plays from the phone: no network, no
                // headers, and the one case where a card is never silent for
                // want of a stream.
                val local = withContext(Dispatchers.IO) {
                    runCatching { Downloads.savedUri(context, id) }.getOrNull()
                }
                val url = local?.toString() ?: withContext(Dispatchers.IO) {
                    runCatching { StreamResolver.resolve(id) }.getOrNull()
                }
                if (url == null) return@launch
                resolved[id] = url
                // A card that was waiting on this stream starts now, rather
                // than staying silent for the rest of its length.
                waiting.takeIfResolved(id)?.let { ready ->
                    play(ready, ReplayClipFades.FADE_IN_MS)
                }
            } finally {
                preparing.remove(id)
            }
        }
    }

    /**
     * Mutes or unmutes, ramping rather than cutting.
     *
     * A hard stop on a playing clip is an audible click, and the story keeps
     * running underneath either way.
     */
    fun setMuted(value: Boolean) {
        if (released || muted == value) return
        muted = value
        if (muted) {
            rampTo(active, 0f, ReplayClipFades.MUTE_MS, stopAtEnd = true)
            abandonFocus()
        } else {
            // Unmuting starts the card's clip again from the top rather than
            // resuming a stopped player mid-buffer: the card is still the card,
            // and its clip is what belongs under it.
            playing?.let { play(it, ReplayClipFades.MUTE_MS) }
        }
    }

    /** Releases everything. The story closing is the only caller. */
    fun release() {
        released = true
        ramps.cancelAll()
        preparing.values.forEach { it.cancel() }
        preparing.clear()
        waiting.clear()
        players.forEach { player ->
            runCatching {
                player.stop()
                player.release()
            }
        }
        abandonFocus()
        playing = null
    }

    // ── internals ────────────────────────────────────────────────────────────

    /** The stream's own headers; a local file needs none. */
    private fun headersFor(url: String): Map<String, String> =
        if (url.startsWith("http")) StreamResolver.mediaHeadersFor(url) else emptyMap()

    private fun mediaItem(song: Song, url: String): MediaItem =
        MediaItem.Builder()
            .setUri(url)
            .setMediaId(song.videoId)
            .setMediaMetadata(
                androidx.media3.common.MediaMetadata.Builder()
                    .setTitle(song.title)
                    .setArtist(song.artist)
                    .build(),
            )
            .build()

    /**
     * Ramps [index]'s player to [target] over [millis].
     *
     * The ramp belongs to [ClipVolumes], which keeps one job per player: a
     * crossfade starts two ramps in the same call, and one shared job made the
     * second cancel the first.
     */
    private fun rampTo(index: Int, target: Float, millis: Int, stopAtEnd: Boolean = false) {
        val player = players[index]
        ramps.ramp(index, target, millis, set = { i, value -> players[i].volume = value }) {
            if (stopAtEnd && target == 0f) player.stop()
        }
    }

    /** The transient request, held only while a clip is actually audible. */
    private fun requestFocus(): Boolean {
        if (holdsFocus) return true
        val manager = audioManager ?: return true
        val request = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(
                android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            .setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener(::onFocusChange, Handler(Looper.getMainLooper()))
            .build()
            .also { focusRequest = it }
        val granted = runCatching {
            manager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }.getOrDefault(false)
        if (granted) {
            holdsFocus = true
        } else {
            TrackLog.w(TAG, "replay soundtrack: focus refused, the story runs silent")
        }
        return granted
    }

    private fun abandonFocus() {
        if (!holdsFocus) return
        holdsFocus = false
        val request = focusRequest ?: return
        runCatching { audioManager?.abandonAudioFocusRequest(request) }
    }

    /**
     * The phone's answer about the audio.
     *
     * Any loss pauses the clip and tells the story to freeze where it is: a
     * card that kept counting down through a call would come back to a story
     * that had moved on in silence, which is the one thing the spec names.
     */
    private fun onFocusChange(event: Int) {
        if (event == AudioManager.AUDIOFOCUS_GAIN) return
        TrackLog.d(TAG, "replay soundtrack: focus lost ($event), freezing the card")
        players.forEach { it.pause() }
        onFocusLost?.invoke()
    }

    private companion object {
        const val TAG = "Replay"
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
    }
}
