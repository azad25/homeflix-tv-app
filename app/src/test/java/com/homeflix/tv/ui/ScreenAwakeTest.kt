package com.homeflix.tv.ui

import androidx.media3.common.Player
import com.homeflix.tv.presentation.ui.ScreenAwake
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenAwakeTest {
    @Test
    fun onlyPlayingOrBufferingKeepsTheScreenOn() {
        assertTrue(ScreenAwake.wanted(true, Player.STATE_READY))
        assertTrue(ScreenAwake.wanted(true, Player.STATE_BUFFERING))
        assertFalse(ScreenAwake.wanted(false, Player.STATE_READY))      // paused
        assertFalse(ScreenAwake.wanted(true, Player.STATE_ENDED))
        assertFalse(ScreenAwake.wanted(true, Player.STATE_IDLE))        // stopped or failed
    }

    @Test
    fun screenStaysOnWhileAnyPlayerStillPlays() {
        val movie = Any()
        val live = Any()
        assertTrue(ScreenAwake.hold(movie, true))
        assertTrue(ScreenAwake.hold(live, true))
        assertTrue(ScreenAwake.hold(live, false))
        assertFalse(ScreenAwake.hold(movie, false))
    }
}
