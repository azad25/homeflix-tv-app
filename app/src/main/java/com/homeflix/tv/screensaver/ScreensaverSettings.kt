package com.homeflix.tv.screensaver

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Screen saver preferences for this TV (Settings → Screen saver). */
@Singleton
class ScreensaverSettings @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("screensaver", Context.MODE_PRIVATE)

    private val _enabled = MutableStateFlow(prefs.getBoolean(KEY_ENABLED, true))
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _delaySec = MutableStateFlow(prefs.getInt(KEY_DELAY, DEFAULT_DELAY_SEC).let { if (it in DELAYS_SEC) it else DEFAULT_DELAY_SEC })
    /** Idle time before the screen saver starts. */
    val delaySec: StateFlow<Int> = _delaySec.asStateFlow()

    private val _sound = MutableStateFlow(prefs.getBoolean(KEY_SOUND, true))
    /** On by default, at a lower volume than a movie; Settings can turn it off for late nights. */
    val sound: StateFlow<Boolean> = _sound.asStateFlow()

    fun setEnabled(on: Boolean) { prefs.edit().putBoolean(KEY_ENABLED, on).apply(); _enabled.value = on }
    fun setSound(on: Boolean) { prefs.edit().putBoolean(KEY_SOUND, on).apply(); _sound.value = on }

    /** Steps through [DELAYS_SEC] (30 s → 1 min → 2 min → 5 min → 10 min → 30 s). */
    fun nextDelay() {
        val i = DELAYS_SEC.indexOf(_delaySec.value)
        val next = DELAYS_SEC[(i + 1) % DELAYS_SEC.size]
        prefs.edit().putInt(KEY_DELAY, next).apply()
        _delaySec.value = next
    }

    companion object {
        val DELAYS_SEC = listOf(30, 60, 120, 300, 600)
        const val DEFAULT_DELAY_SEC = 60
        private const val KEY_ENABLED = "enabled"
        private const val KEY_DELAY = "delay_sec"
        private const val KEY_SOUND = "sound"

        fun delayLabel(sec: Int): String = if (sec < 60) "$sec seconds" else if (sec == 60) "1 minute" else "${sec / 60} minutes"
    }
}
