package com.music.bitchord.dj

import android.content.Context
import android.media.AudioAttributes
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.media3.session.MediaController
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/**
 * The DJ's voice, on the phone itself.
 *
 * Auden renders its lines in the cloud with Fish Audio and puts the resulting clip into the
 * player's queue. Spool has no such thing, and its queue is songs: so the line is spoken by the
 * platform's own text-to-speech, and the music is paused under it and started again after it,
 * because Spool has no ducking anywhere. That is the honest behaviour the settings page states:
 * "The music pauses for the voice."
 *
 * Nothing here needs a key, an account or a network. If the phone has no TTS engine for the
 * language, [ready] is false and the DJ simply shows its line as text, which is always on screen
 * anyway: a missing announcement is a text-only set, never a failure.
 *
 * All calls are on the main thread, like the rest of the session.
 */
class DjVoice(private val context: Context) {

    private var engine: TextToSpeech? = null
    private var language: Locale = Locale.getDefault()
    private var readyFlag = false
    private var speed = 1.0f
    private var speaking = false
    private var resumeAfter = false
    private var controller: MediaController? = null
    private var onFinished: (() -> Unit)? = null
    /** The clip playing right now, when the downloaded voice is the one speaking. */
    private var clipPlayer: android.media.MediaPlayer? = null
    private val utterance = AtomicInteger(0)

    /** The phone can speak the DJ's language right now. */
    val ready: Boolean get() = readyFlag

    /**
     * Starts the engine. [onReady] is called on the main thread once the engine has settled, whether
     * or not the language is there, so the caller can update its state either way.
     */
    fun init(onReady: (Boolean) -> Unit = {}) {
        if (engine != null) {
            onReady(readyFlag)
            return
        }
        engine = TextToSpeech(context.applicationContext) { status ->
            val tts = engine
            if (status != TextToSpeech.SUCCESS || tts == null) {
                readyFlag = false
                onReady(false)
                return@TextToSpeech
            }
            val result = runCatching { tts.setLanguage(language) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
            readyFlag = result != TextToSpeech.LANG_MISSING_DATA && result != TextToSpeech.LANG_NOT_SUPPORTED
            if (readyFlag) {
                tts.setSpeechRate(speed)
                tts.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit
                    override fun onDone(utteranceId: String?) = finish(utteranceId)
                    @Deprecated("The engine still calls this for older utterances")
                    override fun onError(utteranceId: String?) = finish(utteranceId)
                    override fun onError(utteranceId: String?, errorCode: Int) = finish(utteranceId)
                })
            }
            onReady(readyFlag)
        }
    }

    /** The language the DJ writes in. Re-checks the engine against it. */
    fun setLanguage(tag: String) {
        val locale = Locale.forLanguageTag(tag)
        if (locale == language) return
        language = locale
        val tts = engine ?: return
        val result = runCatching { tts.setLanguage(locale) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
        readyFlag = result != TextToSpeech.LANG_MISSING_DATA && result != TextToSpeech.LANG_NOT_SUPPORTED
    }

    fun setSpeed(value: Float) {
        speed = value.coerceIn(0.5f, 1.6f)
        engine?.setSpeechRate(speed)
    }

    /**
     * Speaks [line] over [player]: the music pauses for it and starts again when it ends, or when
     * anything else stops it. [onDone] runs either way, so the caller's state never sticks.
     *
     * A blank line, no engine, or no language support is not an error: [onDone] is called at once
     * and the music is never touched.
     */
    fun say(line: String, player: MediaController?, onDone: () -> Unit = {}) {
        val text = line.trim()
        if (text.isEmpty() || !readyFlag || engine == null) {
            onDone()
            return
        }
        if (speaking) stop()
        controller = player
        onFinished = onDone
        resumeAfter = player?.isPlaying == true
        speaking = true
        if (resumeAfter) runCatching { player?.pause() }
        val id = "spool-dj-${utterance.incrementAndGet()}"
        val params = Bundle()
        val queued = runCatching {
            engine?.speak(text, TextToSpeech.QUEUE_FLUSH, params, id) == TextToSpeech.SUCCESS
        }.getOrDefault(false)
        if (!queued) {
            // Nothing was said: put the music back and let the caller carry on.
            finish(id)
        }
    }

    /**
     * Says a line that was rendered to a file, by the downloaded voice, the same way [say] says one
     * through the phone's own engine: the music pauses under it and starts again after it, and the
     * controller is put back exactly as it was. Returns false when the clip cannot be played, so the
     * caller can fall back to the phone voice rather than leaving the set silent.
     */
    fun sayClip(clip: java.io.File, player: MediaController?, onDone: () -> Unit = {}): Boolean {
        if (!clip.exists() || clip.length() == 0L) return false
        if (speaking) stop()
        controller = player
        onFinished = onDone
        resumeAfter = player?.isPlaying == true
        speaking = true
        if (resumeAfter) runCatching { player?.pause() }
        val mp = android.media.MediaPlayer()
        clipPlayer = mp
        val played = runCatching {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            mp.setDataSource(clip.absolutePath)
            mp.setOnCompletionListener { finish(null) }
            mp.setOnErrorListener { _, _, _ -> finish(null); true }
            mp.prepare()
            mp.start()
            true
        }.getOrDefault(false)
        if (!played) {
            finish(null)
            return false
        }
        return true
    }

    /** Stops a line in progress and restores the music. */
    fun stop() {
        if (!speaking) return
        runCatching { engine?.stop() }
        runCatching { clipPlayer?.stop() }
        finish(null)
    }

    fun release() {
        stop()
        runCatching { engine?.shutdown() }
        engine = null
        readyFlag = false
    }

    private fun finish(utteranceId: String?) {
        if (!speaking) return
        runCatching { clipPlayer?.release() }
        clipPlayer = null
        // A late callback from an older line must not restore the music under a newer one.
        if (utteranceId != null && utteranceId != "spool-dj-${utterance.get()}") return
        speaking = false
        val player = controller
        controller = null
        if (resumeAfter) runCatching { player?.play() }
        resumeAfter = false
        val done = onFinished
        onFinished = null
        Log.d(TAG, "line finished")
        done?.invoke()
    }

    private companion object {
        const val TAG = "SpoolDj"
    }
}
