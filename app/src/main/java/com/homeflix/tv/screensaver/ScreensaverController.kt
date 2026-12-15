package com.homeflix.tv.screensaver

import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import com.homeflix.tv.presentation.ui.ScreenAwake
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
import kotlin.math.roundToLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Who is holding the screen saver back, one entry per screen *instance*.
 *
 * Keyed by a token each composed screen owns, not by its tag: when one
 * episode hands over to the next, both players are composed for a moment and
 * share the tag "player". Keyed by tag, the old player's exit removed the hold
 * the new one had just made, so the next episode played with nothing holding
 * the screen saver back, and it opened mid-episode. Pure, so it's unit tested.
 */
class Holds {
    private val byToken = LinkedHashMap<Any, String>()

    /** [token]'s screen holds (or keeps holding) under [tag]. */
    fun add(token: Any, tag: String) { byToken[token] = tag }

    /** [token]'s screen lets go; true if it was holding. Other screens' holds stay. */
    fun remove(token: Any): Boolean = byToken.remove(token) != null

    fun isEmpty(): Boolean = byToken.isEmpty()
    fun tags(): Set<String> = byToken.values.toSet()
}

/** When the screen saver may start. Pure, so it can be tested without a clock. */
object IdlePolicy {
    /** A paused movie or episode waits this many times longer than Home does (10 min at the default 5). */
    const val PAUSED_FACTOR = 2.0

    /**
     * How much longer than Home each place in the app waits, by the tag its screen
     * passes to [ScreensaverPlace]. With the default 5 minutes: a details page 7,
     * Search and Settings 10. A tag not listed here is a paused player ([PAUSED_FACTOR]).
     */
    val PLACE_FACTORS: Map<String, Double> = mapOf(
        "details" to 1.4,
        "search" to 2.0,
        "settings" to 2.0,
    )

    /** The longest wait among the places on screen (two can be, during a screen change). */
    fun factor(places: Set<String>): Double =
        places.maxOfOrNull { PLACE_FACTORS[it] ?: PAUSED_FACTOR } ?: 1.0

    /** Idle time before the screen saver: [baseMinutes] on Home, longer in the [places] on screen. */
    fun delayMs(baseMinutes: Int, places: Set<String>): Long =
        (baseMinutes.coerceAtLeast(1) * 60_000L * factor(places)).roundToLong()

    /** Browsing ([paused] false) or over a paused movie. */
    fun delayMs(baseMinutes: Int, paused: Boolean): Long =
        delayMs(baseMinutes, if (paused) setOf("player") else emptySet())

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
 * on Home while the app is in front and nothing is playing, like Netflix: never
 * soon after you stop pressing keys. It never starts while any media plays: a
 * player playing or buffering ([ScreenAwake]), a hero trailer on screen, Live TV
 * or Coming Soon's trailers ([block]). A paused movie and some places (details,
 * Search, Settings) [pause] it instead: a longer wait, see [IdlePolicy]. While a
 * dialog has focus (its keys don't reach the activity) it doesn't start.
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

    private val blockers = Holds()   // something is being watched
    private val waitLonger = Holds() // a paused movie or a place with a longer wait
    @Volatile private var windowFocused = true
    @Volatile private var previewPlaying = false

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
                // Second guard: a player that is playing or buffering holds the screen on
                // (ScreenAwake). Whatever the screens report, never start over it.
                val playing = ScreenAwake.anyHeld()
                if (playing) {
                    lastActivity = SystemClock.uptimeMillis()
                    if (_showing.value) hide() // playback started under it (e.g. from a phone)
                }
                // A hero trailer or clip with its first frame on screen holds it back too,
                // without restarting the idle time (it can start in the gap between clips).
                val delayMs = IdlePolicy.delayMs(settings.delayMin.value, waitLonger.tags())
                if (IdlePolicy.shouldStart(settings.enabled.value, foreground, _showing.value,
                        !blockers.isEmpty() || !windowFocused || playing || previewPlaying, idle, delayMs)) {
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

    /** A hero preview (trailer or clip on Home or a details page) is playing on screen. */
    fun onPreviewPlaying(playing: Boolean) { previewPlaying = playing }

    /** How long since the last key press or other input. */
    fun idleMs(): Long = SystemClock.uptimeMillis() - lastActivity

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

    /** The screen owning [token] is being watched: no screen saver (and end one that's showing). */
    fun block(token: Any, tag: String) {
        blockers.add(token, tag)
        if (_showing.value) hide()
    }

    fun unblock(token: Any) {
        if (blockers.remove(token)) lastActivity = SystemClock.uptimeMillis() // the idle time starts when watching stops
    }

    /** The screen owning [token] is a paused movie or a place with a longer wait ([IdlePolicy.PLACE_FACTORS]). */
    fun pause(token: Any, tag: String) {
        waitLonger.add(token, tag)
        lastActivity = SystemClock.uptimeMillis()
    }

    fun unpause(token: Any) { waitLonger.remove(token) }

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
    val token = remember { Any() } // this screen instance (two can share a tag during a hand-over)
    DisposableEffect(saver, token, tag, active) {
        if (active) saver.block(token, tag) else saver.pause(token, tag)
        onDispose { if (active) saver.unblock(token) else saver.unpause(token) }
    }
}

/**
 * This screen is a place with a longer wait before the screen saver (a details
 * page, Search, Settings): the tag picks it from [IdlePolicy.PLACE_FACTORS].
 */
@Composable
fun ScreensaverPlace(tag: String) = BlockScreensaver(tag, active = false)
