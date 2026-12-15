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

    private val _delayMin = MutableStateFlow(prefs.getInt(KEY_DELAY, DEFAULT_DELAY_MIN).let { if (it in DELAYS_MIN) it else DEFAULT_DELAY_MIN })
    /** Minutes with no remote presses on Home before the screen saver starts (longer elsewhere, see IdlePolicy). */
    val delayMin: StateFlow<Int> = _delayMin.asStateFlow()

    private val _sound = MutableStateFlow(prefs.getBoolean(KEY_SOUND, false))
    /** Muted by default; Settings can turn it on (quieter than a movie, fading in at each clip). */
    val sound: StateFlow<Boolean> = _sound.asStateFlow()

    fun setEnabled(on: Boolean) { prefs.edit().putBoolean(KEY_ENABLED, on).apply(); _enabled.value = on }
    fun setSound(on: Boolean) { prefs.edit().putBoolean(KEY_SOUND, on).apply(); _sound.value = on }

    /** Steps through [DELAYS_MIN] (3 → 5 → 10 → 15 → 30 → 3 minutes). */
    fun nextDelay() {
        val i = DELAYS_MIN.indexOf(_delayMin.value)
        val next = DELAYS_MIN[(i + 1) % DELAYS_MIN.size]
        prefs.edit().putInt(KEY_DELAY, next).apply()
        _delayMin.value = next
    }

    companion object {
        val DELAYS_MIN = listOf(3, 5, 10, 15, 30)
        const val DEFAULT_DELAY_MIN = 5
        private const val KEY_ENABLED = "enabled"
        // A new key: the old seconds setting (30 s to 10 min, default 1 min) started far too soon.
        private const val KEY_DELAY = "delay_min"
        private const val KEY_SOUND = "sound"

        fun delayLabel(min: Int): String = "$min minutes"
    }
}
