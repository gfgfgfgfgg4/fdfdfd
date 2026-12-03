package com.vynex.editor.render

import android.content.Context
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.CompositionPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Owns the [CompositionPlayer] used for the editor preview. Main thread only.
 * Re-setting the composition keeps the playhead and play state, so edits feel in-place.
 */
@UnstableApi
class PreviewController(context: Context) {
    val player: CompositionPlayer = CompositionPlayer.Builder(context).build()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    private var hasComposition = false

    init {
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { _isPlaying.value = isPlaying }
            override fun onPlayerError(error: PlaybackException) { _error.value = error.errorCodeName }
        })
    }

    fun setComposition(composition: Composition, positionUs: Long) {
        val resume = player.playWhenReady && hasComposition
        _error.value = null
        player.setComposition(composition, (positionUs / 1000).coerceAtLeast(0))
        player.prepare()
        player.playWhenReady = resume
        hasComposition = true
    }

    fun clear() {
        player.stop()
        hasComposition = false
    }

    val positionUs: Long get() = player.currentPosition * 1000

    fun seekTo(us: Long) { if (hasComposition) player.seekTo((us / 1000).coerceAtLeast(0)) }

    fun togglePlay(durationUs: Long) {
        if (!hasComposition) return
        if (player.isPlaying) player.pause() else {
            if (positionUs >= durationUs - 50_000) player.seekTo(0)
            player.play()
        }
    }

    fun pause() = player.pause()

    fun release() = player.release()
}
