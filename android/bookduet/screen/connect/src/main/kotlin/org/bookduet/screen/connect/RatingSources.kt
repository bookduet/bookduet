package org.bookduet.screen.connect

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import org.bookduet.library.Settings
import org.bookduet.ratings.PhoneSites
import org.bookduet.ratings.RatingChoices
import org.bookduet.ratings.RatingChoices.Show
import org.bookduet.server.InfoSource
import org.bookduet.server.Library

/** Who is asked for ratings: the sites our server asks, or without one those that the phone asks itself. */
@Inject
class RatingSources(private val settings: Settings, private val ours: ServerSources, private val phone: PhoneSites) {

    data class View(
        /** Whether the reader wants to see any. */
        val shown: Boolean = true,
        val server: ServerSources.View = ServerSources.View.Asking,
        val phone: List<PhoneSites.Turned> = emptyList(),
        /** How far our server is with its books. Null for who isn't its owner. */
        val library: Library? = null
    ) {
        /** How many are asked. Null while nobody can say. */
        val works: Int? get() = when {
            !shown -> 0
            server is ServerSources.View.Known ->
                server.all.count { it.kind == InfoSource.Kind.Ratings && it.works }
            server == ServerSources.View.NoServer -> phone.count { it.works }
            else -> null
        }
    }

    val now: Flow<View> = combine(settings.of(RatingChoices.Shown), ours.now, phone.sites) { show, server, phone ->
        // A server asks without a question first: that is what it is there for.
        View(show == Show.Yes || show == Show.Undecided && server != ServerSources.View.NoServer, server, phone)
    }

    suspend fun show(on: Boolean) = settings.set(RatingChoices.Shown, if (on) Show.Yes else Show.No)
}
