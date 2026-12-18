package com.nrityahub.tattaadavu.audio

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory

/**
 * Pure state helper for synchronized Thalam & Sollukattu reference audio controls.
 */
data class ReferenceAudioUiState(
    val enabled: Boolean = true,
    val isPlaying: Boolean = false,
    val isReady: Boolean = false,
    val volume: Float = 0.85f
) {
    fun withClampedVolume(rawVolume: Float): ReferenceAudioUiState =
        copy(volume = rawVolume.coerceIn(0f, 1f))
}

/**
 * Wraps Media3 ExoPlayer to stream ONLY the audio track from the existing Tatta Adavu 1
 * reference video while CameraX records simultaneously.
 */
@OptIn(UnstableApi::class)
class ReferenceAudioController(
    context: Context,
    referenceVideoUrl: String,
    requestHeaders: Map<String, String> = emptyMap(),
    private val onPlayingChanged: (Boolean) -> Unit,
    private val onReadyChanged: (Boolean) -> Unit
) {
    private val player: ExoPlayer = run {
        val httpFactory = DefaultHttpDataSource.Factory().apply {
            if (requestHeaders.isNotEmpty()) {
                setDefaultRequestProperties(requestHeaders)
            }
        }
        ExoPlayer.Builder(context.applicationContext)
            .setMediaSourceFactory(DefaultMediaSourceFactory(httpFactory))
            .build()
    }.apply {
        val attrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        // Handle Android audio focus cleanly and avoid decoding the video track while CameraX runs.
        setAudioAttributes(attrs, /* handleAudioFocus = */ true)
        trackSelectionParameters = trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
            .build()
        repeatMode = Player.REPEAT_MODE_OFF
        volume = 0.85f
        setMediaItem(MediaItem.fromUri(referenceVideoUrl))
        prepare()
        playWhenReady = false
    }

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            onPlayingChanged(isPlaying)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            onReadyChanged(playbackState == Player.STATE_READY)
            if (playbackState == Player.STATE_ENDED) {
                player.seekTo(0)
                player.pause()
                onPlayingChanged(false)
            }
        }
    }

    init {
        player.addListener(listener)
    }

    fun startFromBeginning() {
        player.seekTo(0)
        player.playWhenReady = true
        player.play()
    }

    fun playOrResume() {
        if (player.playbackState == Player.STATE_ENDED) {
            player.seekTo(0)
        }
        player.playWhenReady = true
        player.play()
    }

    fun pause() {
        player.playWhenReady = false
        player.pause()
    }

    fun restart() {
        player.seekTo(0)
        player.playWhenReady = true
        player.play()
    }

    fun stopAndReset() {
        player.playWhenReady = false
        player.pause()
        player.seekTo(0)
    }

    fun setVolume(value: Float) {
        player.volume = value.coerceIn(0f, 1f)
    }

    fun release() {
        player.removeListener(listener)
        player.stop()
        player.release()
    }
}
