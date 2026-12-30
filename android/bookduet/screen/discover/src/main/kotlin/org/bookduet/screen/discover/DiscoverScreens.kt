package org.bookduet.screen.discover

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.paging.compose.collectAsLazyPagingItems
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.launch
import org.bookduet.library.Undo
import org.bookduet.nav.BookRef
import org.bookduet.nav.DiscoverPart
import org.bookduet.nav.Go
import org.bookduet.nav.LocalOutside
import org.bookduet.nav.Screens
import org.bookduet.nav.To
import org.bookduet.nav.listen
import org.bookduet.server.Suggestions.Kind
import org.bookduet.store.Others
import org.bookduet.suggestions.Bestsellers
import org.bookduet.suggestions.FreeAsk
import org.bookduet.suggestions.RowTaps
import org.bookduet.suggestions.Suggestion
import org.bookduet.ui.LocalMessages
import org.bookduet.ui.R as UiR

@Inject
class BestParts(val lists: BestLists, val bestsellers: Bestsellers, val filter: KeptFilter)

@ContributesIntoSet(AppScope::class)
@Inject
class DiscoverScreens(
    private val parts: DiscoverParts,
    private val best: BestParts,
    private val search: SearchParts,
    private val others: Others
) : Screens {

    override fun EntryProviderScope<To>.screens(go: Go) {
        // The four parts are one screen, so that each is where it was when one comes back to it.
        entry<To.Discover>(clazzContentKey = { "discover" }) { Discover(it.part, go) }
        entry<To.WhyThis> { Why(it, go) }
        entry<To.RowOptions> { Options(it, go) }
        entry<To.BestOf> { place -> place.row?.let { Whole(it, place.yours, go) } ?: Best(place, go) }
        entry<To.Filter> { place ->
            val model = viewModel { FilterModel(best.lists, search.advice, parts.ways, best.filter, place.genre) }
            val state by model.state.collectAsStateWithLifecycle()
            state?.let { FilterSheet(it, model::change, { go.to(To.BestOf(place.genre)) }) }
        }
        entry<To.Search> { Search(it.text, go) }
        entry<To.Bestsellers> {
            val model =
                viewModel { BestsellersModel(best.bestsellers, parts.hand, best.filter, parts.clock) }
            val state by model.state.collectAsStateWithLifecycle()
            val scope = rememberCoroutineScope()
            BestsellersScreen(
                state,
                model.today,
                model::open,
                model::sort,
                opener(go),
                { one -> scope.launch { go.to(To.WhyThis(null, parts.hand.open(one))) } },
                go::to,
                model::again,
                go::back
            )
        }
        entry<To.BestAuthors> {
            val model = viewModel { BestAuthorsModel(search.advice, parts.shelf, parts.ways, parts.clock) }
            val state by model.state.collectAsStateWithLifecycle()
            BestAuthorsScreen(state, model.today, model::open, go::to, model::again, go::back)
        }
    }

    /** Opens the page of a book, which first gets a number when it isn't the reader's. */
    @Composable
    private fun opener(go: Go): (Suggestion) -> Unit {
        val scope = rememberCoroutineScope()
        return { one -> scope.launch { go.to(To.Book(parts.hand.open(one))) } }
    }

    @Composable
    private fun Discover(part: DiscoverPart, go: Go) {
        val model = viewModel { DiscoverModel(parts) }
        val scope = rememberCoroutineScope()
        val yours = part == DiscoverPart.Mine
        val taps = RowTaps(
            yours,
            opener(go),
            { row, one -> scope.launch { go.to(To.WhyThis(row.id, parts.hand.open(one), yours)) } },
            go::to
        )
        val free by model.free.collectAsStateWithLifecycle()
        val all by model.all.collectAsStateWithLifecycle()
        val type = { text: String -> model.ask { FreeAsk(text, it.audio, it.language) } }
        DiscoverFrame(part, free.ask.text, type, go::to, all.there) {
            when (part) {
                DiscoverPart.Mine -> {
                    val board by model.mine.collectAsStateWithLifecycle()
                    val arrived by model.arrived.collectAsStateWithLifecycle()
                    val likedBy by model.likedBy.collectAsStateWithLifecycle()
                    val hasBooks by model.hasBooks.collectAsStateWithLifecycle()
                    val genres by model.genres.collectAsStateWithLifecycle()
                    LaunchedEffect(board.rows) { model.seen(board.rows) }
                    val mine = MineState(board, arrived, likedBy, hasBooks != false, genres)
                    MinePart(mine, model.today, taps, model::again) {
                        val book = it.yours ?: return@MinePart
                        if (book.hasText) go.to(To.Read(book.work.id)) else go.listen(book.work.id, hasText = false)
                    }
                }
                DiscoverPart.All -> {
                    val genres by model.genres.collectAsStateWithLifecycle()
                    AllPart(
                        all,
                        genres,
                        free.loved.books,
                        model.today,
                        taps,
                        onNarrators = { one ->
                            one.yours?.let { go.to(To.Narrators(it.work.id)) } ?: taps.onOpen(one)
                        },
                        onAgain = model::again
                    )
                }
                DiscoverPart.Free -> FreePart(free, model.today, FreeTaps(taps.onOpen, model::ask, model::more, go::to))
                DiscoverPart.Shops -> {
                    val shops by model.shops.collectAsStateWithLifecycle()
                    ShopsPart(shops, model.today, taps, model::again)
                }
            }
        }
    }

    @Composable
    private fun Why(place: To.WhyThis, go: Go) {
        val model = viewModel { WhyModel(parts, others, place) }
        val state by model.state.collectAsStateWithLifecycle()
        val does = doing()
        val refused = stringResource(R.string.book_hidden)
        val read = stringResource(R.string.book_read)
        val shown = state ?: return
        val genre = shown.one.book.themes.firstOrNull()
            ?: shown.one.yours?.work?.genres?.lines()?.firstOrNull { it.isNotBlank() }
        WhySheet(
            shown,
            onMore = { go.to(To.BestOf(genre)) }.takeIf { genre != null || shown.inRow },
            onRead = {
                does(read) { parts.says.read(place.book) }
                when (val book = place.book) {
                    is BookRef.Yours -> go.to(To.Finished(book.work))
                    is BookRef.Elsewhere -> go.to(To.Scores(book))
                }
            },
            onRefuse = {
                does(refused) { parts.says.refuse(place.book) }
                go.back()
            }
        )
    }

    @Composable
    private fun Options(place: To.RowOptions, go: Go) {
        val id = place.row
        val row by viewModel { RowModel(parts.discoveries, id, place.yours) }.row.collectAsStateWithLifecycle()
        val genres by parts.ways.genres.collectAsStateWithLifecycle(emptyList())
        val does = doing()
        val hidden = stringResource(R.string.row_hidden)
        val shown = row ?: return
        RowSheet(
            shown,
            onAll = {
                go.to(
                    when (shown.kind) {
                        Kind.LovedInGenres -> To.BestOf(genres.firstOrNull(), yours = place.yours)
                        Kind.Genre -> To.BestOf(shown.about, yours = place.yours)
                        else -> To.BestOf(row = id, yours = place.yours)
                    }
                )
            },
            onGenres = { go.to(To.AddTaste(liked = true)) },
            onHide = {
                does(hidden) {
                    parts.discoveries.hide(id)
                    Undo { parts.discoveries.show(id) }
                }
                go.back()
            }
        )
    }

    /** Does something at once, says so, and lets the reader undo it. It goes on when the screen is gone. */
    @Composable
    private fun doing(): (String, suspend () -> Undo) -> Unit {
        val messages = LocalMessages.current
        val undo = stringResource(UiR.string.undo)
        return { said, what ->
            parts.scope.launch {
                val back = what()
                messages.undoable(said, undo, back::undo)
            }
        }
    }

    @Composable
    private fun Whole(id: String, yours: Boolean, go: Go) {
        val row by viewModel { RowModel(parts.discoveries, id, yours) }.row.collectAsStateWithLifecycle()
        WholeRow(row, opener(go), go::back)
    }

    @Composable
    private fun Best(place: To.BestOf, go: Go) {
        val model = viewModel { BestModel(best.lists, best.filter, place.genre, place.yours) }
        val state by model.state.collectAsStateWithLifecycle()
        BestScreen(state, model.books.collectAsLazyPagingItems(), model::show, opener(go), go::to, go::back)
    }

    @Composable
    private fun Search(start: String, go: Go) {
        val model = viewModel { SearchModel(search, start) }
        val typed by model.text.collectAsStateWithLifecycle()
        val state by model.state.collectAsStateWithLifecycle()
        val genres by model.genres.collectAsStateWithLifecycle()
        val wishes by model.wishes.collectAsStateWithLifecycle()
        val does = doing()
        val remembered = stringResource(R.string.remembered, state.text)
        val outside = LocalOutside.current
        val messages = LocalMessages.current
        SearchScreen(
            typed,
            state,
            model.yours.collectAsLazyPagingItems(),
            genres,
            wishes,
            SearchTaps(
                model::type,
                opener(go),
                go::to,
                onRemember = { text -> does(remembered) { model.remember(text) } },
                onForget = model::forget,
                onElsewhere = { text ->
                    val address = "https://duckduckgo.com/?q=${Uri.encode(text)}"
                    if (!outside.open(address)) messages.say(address)
                },
                onSeen = model::seen
            )
        )
    }
}
