package com.bacojaco.galleryscroll

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters

/** Plays one looping video at a time, always with sound. */
@OptIn(UnstableApi::class)
class VideoPlayer(context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private var current: Uri? = null
    private var allowed = true
    private var interrupted = false

    /** True once the first frame can be seen. */
    var visible by mutableStateOf(false)
        private set
    /** Width divided by height, or 0 until known. */
    var ratio by mutableFloatStateOf(0f)
        private set

    private val player = ExoPlayer.Builder(context)
        .setHandleAudioBecomingNoisy(true)
        .setSeekParameters(SeekParameters.CLOSEST_SYNC)
        .build().apply { repeatMode = Player.REPEAT_MODE_ONE }

    // A short-term request, so other audio pauses now and picks up again afterwards.
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                .build()
        )
        .setOnAudioFocusChangeListener { change ->
            interrupted = change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
            update()
        }
        .build()

    init {
        player.addListener(object : Player.Listener {
            override fun onRenderedFirstFrame() { visible = true }

            override fun onVideoSizeChanged(size: VideoSize) {
                if (size.height > 0) ratio = size.width * size.pixelWidthHeightRatio / size.height
            }

            override fun onTracksChanged(tracks: Tracks) {
                if (tracks.isTypeSelected(C.TRACK_TYPE_AUDIO) && allowed) audio.requestAudioFocus(focus)
            }
        })
    }

    val duration get() = player.duration.coerceAtLeast(0)
    val position get() = player.currentPosition

    /** Null stops playback and lets other audio resume. */
    fun open(uri: Uri?) {
        if (uri == current) return
        current = uri
        visible = false
        ratio = 0f
        interrupted = false
        player.stop()
        player.clearMediaItems()
        player.setPlaybackSpeed(1f)
        if (uri == null) {
            audio.abandonAudioFocusRequest(focus)
        } else {
            player.setMediaItem(MediaItem.fromUri(uri))
            player.prepare()
            update()
        }
    }

    /** Pauses while the menu is open or the app is in the background. */
    fun allow(value: Boolean) {
        if (allowed == value) return
        allowed = value
        if (!value) audio.abandonAudioFocusRequest(focus)
        else if (player.currentTracks.isTypeSelected(C.TRACK_TYPE_AUDIO)) audio.requestAudioFocus(focus)
        if (value) interrupted = false
        update()
    }

    private fun update() {
        player.playWhenReady = current != null && allowed && !interrupted
    }

    /** Plays again after headphones were unplugged. Returns false if it was already playing. */
    fun resume(): Boolean {
        if (current == null || player.playWhenReady) return false
        interrupted = false
        if (player.currentTracks.isTypeSelected(C.TRACK_TYPE_AUDIO)) audio.requestAudioFocus(focus)
        update()
        return true
    }

    fun fast(value: Boolean) = player.setPlaybackSpeed(if (value) 2f else 1f)
    fun seek(to: Long) = player.seekTo(to)
    fun show(view: TextureView) = player.setVideoTextureView(view)
    fun hide(view: TextureView) = player.clearVideoTextureView(view)

    fun release() {
        audio.abandonAudioFocusRequest(focus)
        player.release()
    }
}
