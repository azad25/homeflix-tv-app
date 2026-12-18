package com.homeflix.tv.comingsoon

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Notify Me on the home billboard's Coming Soon slides ("movie:123" keys). */
@HiltViewModel
class HeroNotifyViewModel @Inject constructor(private val repo: ComingSoonRepository) : ViewModel() {
    private val _on = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    /** Choices made here, over what the cached feed says. */
    val on: StateFlow<Map<String, Boolean>> = _on.asStateFlow()

    /** Optimistic, rolled back when the server says no. */
    fun toggle(comingKey: String?, current: Boolean) {
        val key = comingKey ?: return
        val type = key.substringBefore(':', "")
        val id = key.substringAfter(':', "").toIntOrNull() ?: return
        if (type.isEmpty()) return
        val want = !current
        _on.update { it + (key to want) }
        viewModelScope.launch {
            if (repo.setNotify(ComingSoonItem(tmdbId = id, mediaType = type), want).isFailure) {
                _on.update { it + (key to current) }
            }
        }
    }
}
