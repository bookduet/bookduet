package org.bookduet.screen.connect

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import org.bookduet.library.Country
import org.bookduet.nav.To
import org.bookduet.server.InfoSource
import org.bookduet.sources.SourceKind
import org.bookduet.sources.Sources
import org.bookduet.store.Connected
import org.bookduet.store.Connections
import org.bookduet.ui.GoRow
import org.bookduet.ui.Heading
import org.bookduet.ui.Page
import org.bookduet.ui.R as UiR
import org.bookduet.ui.SoftButton
import org.bookduet.ui.booksText

/** Everywhere books, shops and scores come from. */
internal data class SourcesView(
    /** Null while no one can say how many. */
    val folders: Int? = null,
    val onPhone: Int = 0,
    val servers: List<Server> = emptyList(),
    /** Null without a server that knows shops. */
    val shops: Int? = null,
    /** The one whose shops these are. */
    val country: String = "",
    /** How many sites are asked. Null while our server hasn't said. */
    val ratings: Int? = null
) {
    data class Server(val source: Connected, val kind: SourceKind, val books: Int)
}

@Inject
class SourcesModel(
    sources: Sources,
    connections: Connections,
    ours: ServerSources,
    ratings: RatingSources,
    country: Country
) : ViewModel() {

    internal val view = combine(
        sources.connected,
        connections.sizes(),
        ours.now,
        ratings.now,
        country.now
    ) { all, sizes, ours, ratings, mine ->
        val asked = (ours as? ServerSources.View.Known)?.all.orEmpty()
        val kinds = sources.kinds.associateBy { it.id }
        val books = sizes.associate { it.source to it.books }
        val (servers, others) = all.partition { kinds[it.kind]?.shown?.group == SourceKind.Group.Server }
        val phone = others.filter { kinds[it.kind]?.shown?.group != SourceKind.Group.Free }
        val folders = phone.mapNotNull { sources.source(it.id)?.folders?.all()?.first()?.size }
        val free = others.count { kinds[it.kind]?.shown?.group == SourceKind.Group.Free }
        val shops = asked.filter { it.kind == InfoSource.Kind.Shop }.ifEmpty { null }?.count { it.works }
        SourcesView(
            folders.sum().takeIf { folders.isNotEmpty() },
            phone.sumOf { books[it.id] ?: 0 },
            servers.map { SourcesView.Server(it, kinds.getValue(it.kind), books[it.id] ?: 0) },
            shops?.plus(free) ?: free.takeIf { it > 0 },
            mine,
            ratings.works
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(StopAfter), SourcesView())
}

/** Turning the phone takes less than this, in milliseconds. */
internal const val StopAfter = 5000L

@Composable
internal fun SourcesScreen(view: SourcesView, go: (To) -> Unit, onBack: () -> Unit) {
    Page("I1", stringResource(R.string.sources), onBack, bottom = {
        SoftButton(stringResource(R.string.add_source), { go(To.AddSource) }, icon = UiR.drawable.ic_add)
    }) {
        item {
            Heading(stringResource(R.string.your_books))
            GoRow(stringResource(R.string.this_phone), {
                go(To.PhoneFolders)
            }, text = view.phone(), icon = UiR.drawable.ic_phone)
        }
        items(view.servers.size) { index ->
            val server = view.servers[index]
            GoRow(server.source.name, {
                go(To.Source(server.source.id))
            }, text = server.about(), icon = server.kind.shown.icon)
        }
        item {
            Heading(stringResource(R.string.places_to_get))
            val shops = view.shops?.let {
                stringResource(R.string.two_facts, stringResource(R.string.count_on, it), Country.nameOf(view.country))
            }
            GoRow(stringResource(R.string.shops_and_free), {
                go(To.Shops)
            }, text = shops ?: stringResource(R.string.shops_and_free_text), icon = UiR.drawable.ic_shop)
        }
        item {
            Heading(stringResource(R.string.ratings))
            val text = when (view.ratings) {
                null -> stringResource(R.string.rating_sites)
                0 -> stringResource(R.string.off)
                else -> pluralStringResource(R.plurals.sources_on, view.ratings, view.ratings)
            }
            GoRow(text, { go(To.RatingSources) }, icon = UiR.drawable.ic_star)
        }
    }
}

@Composable
private fun SourcesView.phone(): String {
    val books = booksText(onPhone)
    return when {
        folders != null ->
            stringResource(R.string.two_facts, pluralStringResource(R.plurals.folders, folders, folders), books)
        onPhone > 0 -> books
        else -> stringResource(R.string.no_folders)
    }
}

@Composable
private fun SourcesView.Server.about(): String {
    val now = when (Trouble.of(source.problem)) {
        null -> booksText(books)
        Trouble.NoAnswer -> stringResource(R.string.short_no_answer)
        Trouble.Login, Trouble.Certificate -> stringResource(R.string.short_wrong_login)
        Trouble.Other -> stringResource(R.string.short_problem)
    }
    return stringResource(R.string.two_facts, stringResource(kind.shown.name), now)
}
