package com.homeflix.tv.presentation.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.media3.common.Player

/**
 * Keeps the TV from dimming or starting its screen saver while a movie, an
 * episode or a Live TV channel is playing, and lets it go again on pause, stop
 * or exit. Uses the window's keep-screen-on flag, which the system honours for
 * as long as the app is in front, however long the playback runs.
 */
object ScreenAwake {
    /** Playing, or buffering on the way to playing. Paused, ended or idle → let the screen saver run. */
    fun wanted(playWhenReady: Boolean, playbackState: Int): Boolean =
        playWhenReady && (playbackState == Player.STATE_READY || playbackState == Player.STATE_BUFFERING)

    private val holders = HashSet<Any>()

    /** True while any player is playing or buffering to play (the screen saver never starts then). Main thread only. */
    fun anyHeld(): Boolean = holders.isNotEmpty()

    /** Records whether [holder] wants the screen on; true while any holder does. Main thread only. */
    fun hold(holder: Any, on: Boolean): Boolean {
        if (on) holders.add(holder) else holders.remove(holder)
        return holders.isNotEmpty()
    }
}

/** Holds the screen on while [player] plays; releases it when playback pauses or stops, or this leaves the screen. */
@Composable
fun KeepScreenOnWhilePlaying(player: Player) {
    val view = LocalView.current
    DisposableEffect(player, view) {
        val window = view.context.findActivity()?.window
        val holder = Any()
        fun setKeepOn(on: Boolean) {
            val keep = ScreenAwake.hold(holder, on)
            if (window != null) {
                if (keep) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                view.keepScreenOn = keep
            }
        }
        val listener = object : Player.Listener {
            override fun onEvents(p: Player, events: Player.Events) {
                setKeepOn(ScreenAwake.wanted(p.playWhenReady, p.playbackState))
            }
        }
        player.addListener(listener)
        setKeepOn(ScreenAwake.wanted(player.playWhenReady, player.playbackState))
        onDispose {
            player.removeListener(listener)
            setKeepOn(false)
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
