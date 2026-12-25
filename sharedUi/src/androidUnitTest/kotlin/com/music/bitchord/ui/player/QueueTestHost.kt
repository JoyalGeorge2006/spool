package com.music.bitchord.ui.player

import androidx.compose.runtime.Composable
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.model.Song
import dev.chrisbanes.haze.HazeState
import java.lang.reflect.Proxy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The least host the queue needs, for tests only.
 *
 * [InlineQueue] and its rows touch the host for the artwork URL, the party it is
 * in, and — through the settings — a few boolean flows (queue history, reduce
 * animation). Everything else here is the smallest answer that type-checks, so a
 * test that mounts the queue never has to stand up a playback engine.
 *
 * This used to be a reflection proxy over [PlayerHost], which answered by return
 * type and fell through to `InvocationHandler.invokeDefault` for the interface's
 * default methods. That call does not exist in Android's java.lang.reflect, so
 * the whole test source set failed to compile once it moved onto the Android
 * target — which is why this is now written out: twelve members, each one saying
 * what it answers instead of guessing from a Class.
 *
 * [PlayerSettingsSource] stays a proxy. It is thirty-odd flows that the queue
 * reads as booleans, and writing those out would be thirty lines that all say
 * `false`; a wrong type there fails loudly with a ClassCastException, which is
 * the signal to widen this deliberately rather than to trust a guess.
 */
internal fun installQueueTestHost(lockedByHost: Boolean = false) {
    PlayerPlatform.install(QueueOnlyHost(lockedByHost))
}

private class QueueOnlyHost(lockedByHost: Boolean) : PlayerHost {
    override val settings: PlayerSettingsSource = queueOnlySettings()

    override val volume: SystemVolume = object : SystemVolume {
        override val level: StateFlow<Float> = MutableStateFlow(1f)
        override fun set(level: Float) = Unit
        override fun refresh() = Unit
    }

    override val outputFormat: StateFlow<OutputFormatUi> = MutableStateFlow(OutputFormatUi())

    override val party: StateFlow<PartyUi> = MutableStateFlow(PartyUi(controlsLocked = lockedByHost))

    @Composable
    override fun rememberRemoteArtworkUrl(song: Song?): String? = null

    @Composable
    override fun rememberAudioOutputs(): List<AudioOutputDevice> = emptyList()

    @Composable
    override fun rememberOutputPicker(onOpen: () -> Unit): () -> Unit = onOpen

    override fun selectAudioOutput(id: Int?) = Unit

    override suspend fun translateLyrics(
        trackId: String,
        lines: List<LyricLine>,
        targetLanguageTag: String,
    ): LyricsTranslationResult = LyricsTranslationResult.Unavailable

    override suspend fun romanizeLyrics(
        trackId: String,
        lines: List<LyricLine>,
        targetLanguageTag: String,
    ): LyricsRomanizationResult = LyricsRomanizationResult.Unavailable

    override fun showMessage(message: String) = Unit

    @Composable
    override fun AudioPipelineDialog(hazeState: HazeState, isPlaying: Boolean, onDismiss: () -> Unit) = Unit
}

private fun queueOnlySettings(): PlayerSettingsSource {
    val loader = PlayerSettingsSource::class.java.classLoader
    return Proxy.newProxyInstance(loader, arrayOf(PlayerSettingsSource::class.java)) { _, method, _ ->
        when {
            StateFlow::class.java.isAssignableFrom(method.returnType) -> MutableStateFlow(false)
            method.returnType == Void.TYPE -> Unit
            else -> null
        }
    } as PlayerSettingsSource
}
