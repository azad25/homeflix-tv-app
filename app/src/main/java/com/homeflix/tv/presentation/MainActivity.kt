package com.homeflix.tv.presentation

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.activity.ComponentActivity
import androidx.media3.common.util.UnstableApi
import com.homeflix.tv.core.PreviewPlayer
import com.homeflix.tv.presentation.navigation.HomeFlixNavigation
import com.homeflix.tv.presentation.theme.HomeFlixTVTheme
import com.homeflix.tv.presentation.ui.Tv
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@UnstableApi
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var previewPlayer: PreviewPlayer
    @Inject lateinit var castController: com.homeflix.tv.cast.CastController
    @Inject lateinit var updater: com.homeflix.tv.update.AppUpdater
    @Inject lateinit var seriesPreviews: com.homeflix.tv.core.SeriesPreviews
    @Inject lateinit var screensaver: com.homeflix.tv.screensaver.ScreensaverController
    @Inject lateinit var screensaverSlides: com.homeflix.tv.screensaver.ScreensaverRepository

    override fun onStart() {
        super.onStart()
        updater.onForeground()
        screensaver.onForeground(true)
    }

    override fun onStop() {
        super.onStop()
        screensaver.onForeground(false)
        // You may have just watched something: refresh HomeFlix's home-screen row.
        com.homeflix.tv.launcher.HomeScreenSync.refreshSoon(this)
    }

    /**
     * Esc on a keyboard (or a remote that sends it) behaves exactly like Back,
     * everywhere: it's re-sent as a BACK key event, so screens that handle
     * Back themselves (player, Live TV, dialogs) and the system back stack
     * all see the same thing.
     */
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        // Any key ends the screen saver, and that key does nothing else.
        if (screensaver.onKeyEvent(event.keyCode, event.action)) return true
        if (event.keyCode == android.view.KeyEvent.KEYCODE_ESCAPE) {
            val back = android.view.KeyEvent(
                event.downTime, event.eventTime, event.action, android.view.KeyEvent.KEYCODE_BACK,
                event.repeatCount, event.metaState, event.deviceId, event.scanCode, event.flags, event.source
            )
            return super.dispatchKeyEvent(back)
        }
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(ev: android.view.MotionEvent): Boolean {
        screensaver.onUserActivity()
        return super.dispatchGenericMotionEvent(ev)
    }

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        if (ev.actionMasked == android.view.MotionEvent.ACTION_DOWN && screensaver.showing.value) {
            screensaver.hide()
            return true
        }
        screensaver.onUserActivity()
        return super.dispatchTouchEvent(ev)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        screensaver.onWindowFocus(hasFocus) // a dialog is open: its keys don't come through here
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        screensaver.hide() // opened from a card on the TV home screen: show what was picked
        com.homeflix.tv.launcher.DeepLinks.offer(intent) // a card on the TV home screen
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) com.homeflix.tv.launcher.DeepLinks.offer(intent)

        setContent {
            // Pin font scale to 1.0 so the TV's accessibility font size can't
            // inflate the 10-foot typography (Netflix/Prime do the same).
            val base = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = base.density, fontScale = 1f),
                com.homeflix.tv.core.LocalSeriesPreviews provides seriesPreviews,
                com.homeflix.tv.screensaver.LocalScreensaver provides screensaver
            ) {
                HomeFlixTVTheme {
                    // Lists that follow focus on their own glide smoothly; browse rows
                    // and pages opt into their own keyline scrolling (ManualFocusScroll).
                    com.homeflix.tv.presentation.ui.SmoothFocusScroll {
                        Box(Modifier.fillMaxSize().background(Tv.Background)) {
                            // Once the screen saver fully covers the app, the app isn't drawn
                            // underneath it (its animations would cost the clip frames).
                            val coveredBySaver = screensaver.covered.collectAsState()
                            Box(Modifier.fillMaxSize().graphicsLayer { alpha = if (coveredBySaver.value) 0f else 1f }) {
                                HomeFlixNavigation(previewPlayer = previewPlayer, castController = castController, updater = updater)
                            }
                            // Over everything: trailers and new arrivals when the TV sits idle.
                            com.homeflix.tv.screensaver.ScreensaverOverlay(screensaver, screensaverSlides, previewPlayer)
                        }
                    }
                }
            }
        }
    }
}
