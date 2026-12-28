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
import org.bookduet.ratings.PhoneSites
import org.bookduet.server.SourceChange

/** What can be changed about the sites with ratings. */
internal interface RatingsActions {
    /** [key] is the reader's own, for a site that needs one. */
    fun turn(source: String, on: Boolean, key: String? = null)

    /** The same for a site that the phone asks itself. */
    fun turnHere(site: String, on: Boolean)
    fun show(on: Boolean)
    fun again()
}

@Inject
class RatingsModel(
    private val sources: ServerSources,
    private val ratings: RatingSources,
    private val phone: PhoneSites,
    formats: Set<HistoryFormat>
) : ViewModel(), RatingsActions {
    /** The services with a page of their own to sign in on, and whether one can. */
    internal val accounts: Map<String, Boolean> =
        formats.mapNotNull { format -> format.account?.let { format.id to it.signIn.possible } }.toMap()

    /** Null until it is known what the reader wants. */
    internal val view = ratings.now.stateIn(viewModelScope, SharingStarted.WhileSubscribed(StopAfter), null)

    private val refusals = Channel<Unit>(Channel.CONFLATED)
    internal val refused: Flow<Unit> = refusals.receiveAsFlow()

    override fun turn(source: String, on: Boolean, key: String?) {
        viewModelScope.launch {
            if (!sources.change(source, SourceChange(on = on, token = key))) refusals.send(Unit)
        }
    }

    override fun turnHere(site: String, on: Boolean) {
        viewModelScope.launch { phone.turn(site, on) }
    }

    override fun show(on: Boolean) {
        viewModelScope.launch { ratings.show(on) }
    }

    override fun again() = sources.again()
}
