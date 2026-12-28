package org.bookduet.screen.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.bookduet.library.Settings

class ArrangeHomeModel(private val settings: Settings) : ViewModel() {
    /** Null until the phone has been asked. */
    val chosen: StateFlow<List<HomePart>?> =
        settings.of(HomePart.Chosen).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), null)

    fun arrange(parts: List<HomePart>) {
        viewModelScope.launch { settings.set(HomePart.Chosen, parts) }
    }

    fun reset() = arrange(HomePart.AtFirst)
}
