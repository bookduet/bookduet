package org.bookduet.screen.connect

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.bookduet.library.history.HistoryFormat
import org.bookduet.server.SourceChange

/** What can be changed about the sites with ratings. */
internal interface RatingsActions {
    /** [key] is the reader's own, for a site that needs one. */
    fun turn(source: String, on: Boolean, key: String? = null)
    fun again()
}

@Inject
class RatingsModel(private val sources: ServerSources, formats: Set<HistoryFormat>) : ViewModel(), RatingsActions {
    /** The services with a page of their own to sign in on. */
    internal val accounts = formats.filter { it.account != null }.map { it.id }.toSet()

    internal val view = sources.now
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(StopAfter), ServerSources.View.Asking)

    private val refusals = Channel<Unit>(Channel.CONFLATED)
    internal val refused: Flow<Unit> = refusals.receiveAsFlow()

    override fun turn(source: String, on: Boolean, key: String?) {
        viewModelScope.launch {
            if (!sources.change(source, SourceChange(on = on, token = key))) refusals.send(Unit)
        }
    }

    override fun again() = sources.again()
}
