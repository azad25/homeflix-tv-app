package com.homeflix.tv.presentation.screens.player

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Subtitle look for this TV (Audio & Subtitles → Size). One setting for every movie, show and channel. */
@Singleton
class SubtitleSettings @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("subtitles", Context.MODE_PRIVATE)

    private val _size = MutableStateFlow(SubtitleSize.of(prefs.getString(KEY_SIZE, null)))
    val size: StateFlow<SubtitleSize> = _size.asStateFlow()

    fun setSize(size: SubtitleSize) {
        prefs.edit().putString(KEY_SIZE, size.name).apply()
        _size.value = size
    }

    private companion object { const val KEY_SIZE = "size" }
}
