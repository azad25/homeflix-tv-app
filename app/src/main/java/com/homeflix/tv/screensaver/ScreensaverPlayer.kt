package com.homeflix.tv.screensaver

import android.content.Context
import android.view.TextureView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.homeflix.tv.core.PreviewPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The screen saver's own small player. It exists only while the screen saver
 * shows (the hero previews are suspended and a paused movie gives up its
 * decoder meanwhile, so there's still one video decoder in use). Clips are
 * read through the same disk cache as the hero previews.
 */
@UnstableApi
class ScreensaverPlayer(context: Context, private val withSound: Boolean) {
    sealed interface State {
        data object Idle : State
        data object Loading : State
        /** Its first frame is ready on screen (paused until [start], or playing). */
        data object Playing : State
        data object Ended : State
        data object Failed : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    private val _aspect = MutableStateFlow(16f / 9f)
    val videoAspect: StateFlow<Float> = _aspect.asStateFlow()

    private val player: ExoPlayer = run {
        val upstream = DefaultHttpDataSource.Factory()
            .setConnectTimeoutMs(4_000).setReadTimeoutMs(8_000).setAllowCrossProtocolRedirects(true)
        val cached = CacheDataSource.Factory()
            .setCache(PreviewPlayer.sharedCache(context))
            .setUpstreamDataSourceFactory(upstream)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        // Enough buffer that a trailer never stalls mid-play (the old 0.7 s start
        // buffer stuttered); it fills while the backdrop shows, so starts stay quick.
        val load = DefaultLoadControl.Builder()
            .setBufferDurationsMs(6_000, 20_000, 2_000, 4_000)
            .setTargetBufferBytes(24 * 1024 * 1024)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()
        ExoPlayer.Builder(context)
            .setLoadControl(load)
            .setMediaSourceFactory(DefaultMediaSourceFactory(cached))
            .build()
    }

    init {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, !withSound) // muted: no audio decoder at all
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .setMaxVideoSize(1920, 1080)
            .build()
        // Sound on: quiet, and other apps' audio is left alone (no audio focus).
        player.setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
            false
        )
        player.volume = if (withSound) SOUND_VOLUME else 0f
        player.repeatMode = Player.REPEAT_MODE_OFF
        player.addListener(object : Player.Listener {
            override fun onRenderedFirstFrame() { _state.value = State.Playing }
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) _state.value = State.Ended
            }
            override fun onPlayerError(error: PlaybackException) { _state.value = State.Failed }
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    _aspect.value = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
                }
            }
        })
    }

    /**
     * Loads [url] at [startSec] (a trailer's highlight) paused: it buffers and
     * its first frame is drawn ([State.Playing]) while the backdrop still
     * shows, and [start] then plays it with no wait.
     */
    fun load(url: String, startSec: Double) {
        _state.value = State.Loading
        player.setMediaItem(MediaItem.fromUri(url), (startSec * 1_000).toLong().coerceAtLeast(0))
        player.playWhenReady = false
        player.prepare()
    }

    /** Plays the loaded clip; with sound on, its sound fades in over [FADE_IN_MS] instead of starting at full. */
    fun start() {
        if (withSound) {
            fadeIn?.cancel()
            player.volume = 0f
            fadeIn = scope.launch {
                for (i in 1..FADE_IN_STEPS) {
                    delay(FADE_IN_MS / FADE_IN_STEPS)
                    player.volume = SOUND_VOLUME * i / FADE_IN_STEPS
                }
            }
        }
        player.playWhenReady = true
    }

    /** Fades out over ~0.5 s then stops (so sound never cuts off mid-word). */
    suspend fun fadeOutAndStop() {
        fadeIn?.cancel()
        if (withSound && player.isPlaying) {
            val from = player.volume // may still be fading in
            for (i in 5 downTo 0) { player.volume = from * i / 5f; delay(90) }
        }
        stop()
        player.volume = if (withSound) SOUND_VOLUME else 0f
    }

    fun stop() {
        fadeIn?.cancel()
        player.playWhenReady = false
        player.stop()
        player.clearMediaItems()
        _state.value = State.Idle
    }

    fun attach(view: TextureView) = player.setVideoTextureView(view)
    fun detach(view: TextureView) = player.clearVideoTextureView(view)

    fun release() {
        scope.cancel()
        player.release()
        _state.value = State.Idle
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var fadeIn: Job? = null

    private companion object {
        const val SOUND_VOLUME = 0.35f
        const val FADE_IN_MS = 1_500L
        const val FADE_IN_STEPS = 15
    }
}
