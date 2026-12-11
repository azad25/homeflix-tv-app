package com.homeflix.tv.screensaver

import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** When the screen saver may start. Pure, so it can be tested without a clock. */
object IdlePolicy {
    fun shouldStart(
        enabled: Boolean,
        foreground: Boolean,
        showing: Boolean,
        blocked: Boolean,
        idleMs: Long,
        delayMs: Long
    ): Boolean = enabled && foreground && !showing && !blocked && idleMs >= delayMs
}

/**
 * Decides when the Netflix-style screen saver shows (see [ScreensaverOverlay]).
 *
 * It starts after [ScreensaverSettings.delaySec] with no remote presses while
 * the app is in front and nothing is being watched. Screens that are "watching"
 * (a movie playing, Live TV, Coming Soon's trailers) [block] it; a paused movie
 * doesn't. Any key ends it, and that key does nothing else.
 */
@Singleton
class ScreensaverController @Inject constructor(val settings: ScreensaverSettings) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watchJob: Job? = null
    private var foreground = false
    @Volatile private var lastActivity = SystemClock.uptimeMillis()
    /** The key that ended the screen saver: its repeats and its release are swallowed too. */
    private var swallowKey: Int? = null

    private val _showing = MutableStateFlow(false)
    val showing: StateFlow<Boolean> = _showing.asStateFlow()

    private val blockers = MutableStateFlow<Set<String>>(emptySet())

    /** The app came to the front (true) or went away (false). */
    fun onForeground(inFront: Boolean) {
        foreground = inFront
        lastActivity = SystemClock.uptimeMillis()
        watchJob?.cancel()
        if (!inFront) { hide(); return }
        watchJob = scope.launch {
            while (isActive) {
                delay(CHECK_MS)
                val idle = SystemClock.uptimeMillis() - lastActivity
                if (IdlePolicy.shouldStart(settings.enabled.value, foreground, _showing.value,
                        blockers.value.isNotEmpty(), idle, settings.delaySec.value * 1_000L)) {
                    _showing.value = true
                }
            }
        }
    }

    /** Any user input that isn't a key (touch, mouse, a remote's pointer). */
    fun onUserActivity() { lastActivity = SystemClock.uptimeMillis() }

    /**
     * Every key event goes through here first.
     * @return true when the event was used to end the screen saver.
     */
    fun onKeyEvent(keyCode: Int, action: Int): Boolean {
        lastActivity = SystemClock.uptimeMillis()
        if (_showing.value) {
            swallowKey = keyCode
            if (action == KeyEvent.ACTION_DOWN) hide()
            if (action == KeyEvent.ACTION_UP) swallowKey = null
            return true
        }
        if (swallowKey == keyCode) {
            if (action == KeyEvent.ACTION_UP) swallowKey = null
            return true
        }
        return false
    }

    /** Settings → "Show the screen saver now". */
    fun showNow() { if (foreground) _showing.value = true }

    fun hide() {
        _showing.value = false
        lastActivity = SystemClock.uptimeMillis()
    }

    /** Something is being watched: no screen saver (and end one that's showing). */
    fun block(tag: String) {
        blockers.value = blockers.value + tag
        if (_showing.value) hide()
    }

    fun unblock(tag: String) {
        if (tag !in blockers.value) return
        blockers.value = blockers.value - tag
        lastActivity = SystemClock.uptimeMillis() // the idle time starts when watching stops
    }

    private companion object { const val CHECK_MS = 1_000L }
}

val LocalScreensaver = staticCompositionLocalOf<ScreensaverController?> { null }

/** No screen saver while this is composed and [active] (e.g. a channel or movie playing). */
@Composable
fun BlockScreensaver(tag: String, active: Boolean = true) {
    val saver = LocalScreensaver.current ?: return
    DisposableEffect(saver, tag, active) {
        if (active) saver.block(tag)
        onDispose { saver.unblock(tag) }
    }
}
