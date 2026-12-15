package com.homeflix.tv.core

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.homeflix.tv.screensaver.LocalScreensaver
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LibraryWatchViewModel @Inject constructor(val watcher: LibraryWatcher) : ViewModel()

/**
 * While a browse page is on screen, looks for library changes in the quiet
 * moments: one tiny version request every [IDLE_CHECK_MS] when no key was
 * pressed for [QUIET_MS], never while the screen saver is up. It runs only
 * while the browse shell is resumed, so never during playback or with the app
 * in the background. Also looks right away when the screen saver closes and
 * when the cast socket reconnects (e.g. after a server restart).
 *
 * A changed version reaches the pages through [LibrarySync.version]; each page
 * rebuilds once. A server push skips the wait entirely.
 */
@Composable
fun LibraryAutoRefresh(watcher: LibraryWatcher) {
    val saver = LocalScreensaver.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(watcher) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            launch { LibrarySync.checkRequests.collect { watcher.check() } }
            saver?.let { s -> launch { s.showing.drop(1).filter { !it }.collect { watcher.check() } } }
            var due = SystemClock.elapsedRealtime() + IDLE_CHECK_MS
            while (true) {
                delay(TICK_MS)
                if (SystemClock.elapsedRealtime() < due) continue
                if (saver != null && (saver.showing.value || saver.idleMs() < QUIET_MS)) continue
                watcher.check()
                due = SystemClock.elapsedRealtime() + IDLE_CHECK_MS
            }
        }
    }
}

private const val IDLE_CHECK_MS = 5 * 60_000L
private const val QUIET_MS = 30_000L
private const val TICK_MS = 15_000L
