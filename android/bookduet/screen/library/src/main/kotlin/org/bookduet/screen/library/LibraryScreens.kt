package org.bookduet.screen.library

import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.paging.compose.collectAsLazyPagingItems
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import java.text.NumberFormat
import java.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.bookduet.library.Following
import org.bookduet.library.Listable
import org.bookduet.library.NextReads
import org.bookduet.library.Undo
import org.bookduet.nav.BookRef
import org.bookduet.nav.Go
import org.bookduet.nav.LibraryPart
import org.bookduet.nav.Screens
import org.bookduet.nav.To
import org.bookduet.nav.listen
import org.bookduet.ratings.RatingSite
import org.bookduet.server.KnownBook
import org.bookduet.server.toOther
import org.bookduet.store.Connections
import org.bookduet.store.Others
import org.bookduet.ui.LocalMessages
import org.bookduet.ui.R as UiR

/** Android keeps the way through the app in little space: more books than this don't fit in it. */
private const val MostForList = 1_000

@ContributesIntoSet(AppScope::class)
@Inject
class LibraryScreens(
    private val parts: LibraryParts,
    private val next: NextReads,
    private val others: Others,
    private val connections: Connections,
    private val following: Following,
    private val clock: Clock
) : Screens {

    override fun EntryProviderScope<To>.screens(go: Go) {
        // The four parts are one screen, so that a search stays when another part is opened.
        entry<To.Library>(clazzContentKey = { it.list?.let { list -> "list $list" } ?: "library" }) { place ->
            place.list?.let { List(it, go) } ?: Library(place.part, go)
        }
        entry<To.SortAndFilter> {
            val model = viewModel { SortViewModel(parts.shown, parts.shelf, connections) }
            val state by model.state.collectAsStateWithLifecycle()
            state?.let { SortAndFilter(it, model::change, { go.to(To.Library()) }) }
        }
        entry<To.Series> { place ->
            val model = viewModel { SeriesViewModel(parts, next, clock, place.name, place.author) }
            val state by model.state.collectAsStateWithLifecycle()
            val find = openElsewhere(go)
            state?.let {
                SeriesScreen(
                    it,
                    PartTaps(
                        { work -> go.to(To.Book(BookRef.Yours(work))) },
                        { book ->
                            if (book.hasText) go.to(To.Read(book.work.id)) else go.listen(book.work.id, hasText = false)
                        },
                        find,
                        go::back
                    )
                )
            }
        }
        entry<To.Author> { place ->
            val model = viewModel { AuthorViewModel(parts, next, following, place.name) }
            val state by model.state.collectAsStateWithLifecycle()
            AuthorScreen(
                state,
                model.books.collectAsLazyPagingItems(),
                AuthorTaps(
                    { work -> go.to(To.Book(BookRef.Yours(work))) },
                    openElsewhere(go),
                    model::show,
                    model::follow,
                    model::seen,
                    go::back
                )
            )
        }
        entry<To.AddToList> { place ->
            val books = Listable(
                place.books.filterIsInstance<BookRef.Yours>().map { it.work },
                place.books.filterIsInstance<BookRef.Elsewhere>().map { it.id }
            )
            val model = viewModel { AddToListViewModel(parts.lists, books) }
            val state by model.state.collectAsStateWithLifecycle()
            state?.let { AddToList(it, books.count == 0, model::tick, model::make, go::back) }
        }
    }

    /** Remembers a book our server named, so that its page can be opened. */
    @Composable
    private fun openElsewhere(go: Go): (KnownBook) -> Unit {
        val scope = rememberCoroutineScope()
        return { book -> scope.launch { go.to(To.Book(BookRef.Elsewhere(others.remember(book.toOther())))) } }
    }

    @Composable
    private fun Library(part: LibraryPart, go: Go) {
        val model = viewModel { LibraryViewModel(parts) }
        val shown by model.shown.collectAsStateWithLifecycle()
        val text by model.text.collectAsStateWithLifecycle()
        val ticked by model.ticked.collectAsStateWithLifecycle()
        val scope = rememberCoroutineScope()
        val books = model.books.collectAsLazyPagingItems()
        // One for both grids, so that ticking a book leaves it where it is.
        val grid = rememberLazyGridState()
        val taps = BookTaps({ go.to(To.Book(BookRef.Yours(it))) }, model::tick, model::seen)
        if (ticked.isNotEmpty()) {
            val toSave by model.toSave.collectAsStateWithLifecycle()
            return SelectScreen(books, ticked, toSave, grid, taps, selectTaps(model, ticked, scope, go))
        }
        LibraryFrame(part, text, model::search, { go.to(To.SortAndFilter) }, { go.to(To.Library(it)) }) {
            when (part) {
                LibraryPart.Books -> shown?.let {
                    val sites by model.sitesToAsk.collectAsStateWithLifecycle()
                    val ask = sites.asked(model::showRatings)
                    BooksPart(it, books, grid, taps, ask) { how -> scope.launch { model.change(how) } }
                }
                LibraryPart.Series -> SeriesPart(
                    model.series.collectAsLazyPagingItems(),
                    model::sizeOf,
                    { go.to(To.Series(it.name, it.author)) }
                )
                LibraryPart.Authors -> {
                    val read by model.authorsRead.collectAsStateWithLifecycle()
                    AuthorsPart(read, model.authors.collectAsLazyPagingItems(), { go.to(To.Author(it)) })
                }
                LibraryPart.Lists -> {
                    val lists by model.lists.collectAsStateWithLifecycle()
                    ListsPart(
                        lists,
                        text,
                        { go.to(To.Library(LibraryPart.Books, it)) },
                        { go.to(To.NotMyTaste) },
                        { go.to(To.AddToList()) }
                    )
                }
            }
        }
    }

    @Composable
    private fun selectTaps(model: LibraryViewModel, ticked: Set<Long>, scope: CoroutineScope, go: Go): SelectTaps {
        val messages = LocalMessages.current
        val resources = LocalResources.current
        val undoText = stringResource(UiR.string.undo)
        val numbers = NumberFormat.getIntegerInstance()
        val count = ticked.size
        fun undoable(what: Int, how: suspend () -> Undo) {
            // The books are unticked at once, so the reader may be gone before it is done.
            scope.launch(NonCancellable) {
                val undo = how()
                messages.undoable(resources.getQuantityString(what, count, numbers.format(count)), undoText, undo::undo)
            }
        }
        return SelectTaps(
            onClose = model::untick,
            onAll = { scope.launch { model.tickAll() } },
            onSave = {
                scope.launch {
                    withContext(NonCancellable) { model.save() }
                    if (isActive) go.to(To.Downloads)
                }
            },
            onAddToList = {
                if (count > MostForList) {
                    messages.say(resources.getString(R.string.too_many_for_list, numbers.format(MostForList)))
                } else {
                    go.to(To.AddToList(ticked.map(BookRef::Yours)))
                }
            },
            onFinish = { undoable(R.plurals.were_finished, model::finish) },
            onRefuse = { undoable(R.plurals.were_refused, model::refuse) }
        )
    }

    @Composable
    private fun List(list: Long, go: Go) {
        val model = viewModel { ListViewModel(parts, list) }
        val state by model.state.collectAsStateWithLifecycle()
        val scope = rememberCoroutineScope()
        val messages = LocalMessages.current
        val resources = LocalResources.current
        val undoText = stringResource(UiR.string.undo)
        val back = { go.to(To.Library(LibraryPart.Lists)) }
        state?.let { shown ->
            ListScreen(
                shown,
                model.books.collectAsLazyPagingItems(),
                BookTaps({ go.to(To.Book(BookRef.Yours(it))) }, {}, model::seen),
                ListTaps(
                    { go.to(To.Book(BookRef.Elsewhere(it))) },
                    model::rename,
                    {
                        scope.launch {
                            val undo = model.delete()
                            messages.undoable(
                                resources.getString(R.string.list_deleted, shown.list.name),
                                undoText,
                                undo::undo
                            )
                            back()
                        }
                    },
                    back
                )
            )
        }
    }
}

private fun List<RatingSite>.asked(answer: (Boolean) -> Unit): AskForRatings? =
    if (isEmpty()) null else AskForRatings(map { it.name }, filter { it.knowsReader }.map { it.name }, answer)
