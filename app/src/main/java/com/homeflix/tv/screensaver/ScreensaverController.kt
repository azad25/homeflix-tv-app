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
    /** A paused movie or episode waits this many times longer than browsing does. */
    const val PAUSED_FACTOR = 2

    /** Idle time before the screen saver: [baseMinutes] while browsing, longer over a paused movie. */
    fun delayMs(baseMinutes: Int, paused: Boolean): Long =
        baseMinutes.coerceAtLeast(1) * 60_000L * (if (paused) PAUSED_FACTOR else 1)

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
 * It starts after [ScreensaverSettings.delayMin] minutes with no remote presses
 * while the app is in front and nothing is being watched, like Netflix: never
 * soon after you stop pressing keys. Screens that are "watching" (a movie
 * playing, Live TV, Coming Soon's trailers) [block] it. A paused movie [pause]s
 * it instead: the wait is [IdlePolicy.PAUSED_FACTOR] times longer there. While
 * a dialog has focus (its keys don't reach the activity) it doesn't start.
 * Any key ends it, and that key does nothing else.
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

    private val _covered = MutableStateFlow(false)
    /** The screen saver has fully faded in over the app: the app needn't be drawn. */
    val covered: StateFlow<Boolean> = _covered.asStateFlow()

    private val blockers = MutableStateFlow<Set<String>>(emptySet())
    private val pausedHere = MutableStateFlow<Set<String>>(emptySet())
    @Volatile private var windowFocused = true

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
                val delayMs = IdlePolicy.delayMs(settings.delayMin.value, pausedHere.value.isNotEmpty())
                if (IdlePolicy.shouldStart(settings.enabled.value, foreground, _showing.value,
                        blockers.value.isNotEmpty() || !windowFocused, idle, delayMs)) {
                    _showing.value = true
                }
            }
        }
    }

    /**
     * The app's window gained or lost focus. A dialog (rating, update prompt,
     * text entry) takes it, and its keys never reach [onKeyEvent], so no
     * screen saver while one is open; the idle time restarts when it closes.
     */
    fun onWindowFocus(focused: Boolean) {
        if (focused && !windowFocused) lastActivity = SystemClock.uptimeMillis()
        windowFocused = focused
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

    /** Set by the overlay once its fade-in is done (true) or when it goes away (false). */
    fun setCovered(on: Boolean) { _covered.value = on && _showing.value }

    fun hide() {
        _covered.value = false // the app is drawn again before the screen saver fades out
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

    /** Something watchable is on screen but paused (a movie): the longer wait applies. */
    fun pause(tag: String) {
        pausedHere.value = pausedHere.value + tag
        lastActivity = SystemClock.uptimeMillis()
    }

    fun unpause(tag: String) {
        pausedHere.value = pausedHere.value - tag
    }

    private companion object { const val CHECK_MS = 1_000L }
}

val LocalScreensaver = staticCompositionLocalOf<ScreensaverController?> { null }

/**
 * No screen saver while this is composed and [active] (e.g. a channel or movie
 * playing). Composed but not active (the movie paused), it may start, after
 * the longer paused wait.
 */
@Composable
fun BlockScreensaver(tag: String, active: Boolean = true) {
    val saver = LocalScreensaver.current ?: return
    DisposableEffect(saver, tag, active) {
        if (active) saver.block(tag) else saver.pause(tag)
        onDispose { if (active) saver.unblock(tag) else saver.unpause(tag) }
    }
}
