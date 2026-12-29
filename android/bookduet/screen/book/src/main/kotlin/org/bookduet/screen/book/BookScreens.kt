package org.bookduet.screen.book

import android.content.ClipData
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.bookduet.library.ShelfBook
import org.bookduet.library.Undo
import org.bookduet.nav.BookRef
import org.bookduet.nav.Go
import org.bookduet.nav.Screens
import org.bookduet.nav.To
import org.bookduet.nav.listen
import org.bookduet.server.toOther
import org.bookduet.store.Other
import org.bookduet.store.Others
import org.bookduet.store.Work
import org.bookduet.store.isAudio
import org.bookduet.ui.LocalMessages
import org.bookduet.ui.R as UiR

@ContributesIntoSet(AppScope::class)
@Inject
class BookScreens(
    private val parts: BookParts,
    private val more: BookAdvice,
    private val others: Others,
    private val elsewhere: ElsewhereScreens
) : Screens {

    override fun EntryProviderScope<To>.screens(go: Go) {
        entry<To.Book> { place ->
            when (val book = place.book) {
                is BookRef.Yours -> Yours(book, go)
                is BookRef.Elsewhere -> elsewhere.Book(book, go)
            }
        }
        entry<To.BookMenu> { Menu(it.work, go) }
        entry<To.AboutBook> { About(it.book, go) }
        entry<To.Editions> { Editions(it.work, go) }
        entry<To.Finished> { place ->
            val model = viewModel { FinishedViewModel(parts, more, place.work) }
            val state by model.state.collectAsStateWithLifecycle()
            state?.let {
                FinishedScreen(
                    it,
                    FinishedTaps(
                        model::rate,
                        { work -> go.to(To.Book(BookRef.Yours(work))) },
                        { book -> go.open(book) },
                        go::back
                    )
                )
            }
        }
    }

    private fun Go.open(book: ShelfBook) =
        if (book.hasText) to(To.Read(book.work.id)) else listen(book.work.id, hasText = false)

    @Composable
    private fun Yours(book: BookRef.Yours, go: Go) {
        val model = viewModel { BookViewModel(parts, more, book.work) }
        val state by model.state.collectAsStateWithLifecycle()
        val recorded by model.recorded.collectAsStateWithLifecycle()
        val scope = rememberCoroutineScope()
        val shown = state?.copy(recorded = recorded) ?: return
        BookScreen(
            shown,
            BookTaps(
                onOpen = { listen ->
                    if (listen) go.listen(book.work, shown.book.hasText) else go.to(To.Read(book.work))
                },
                rating = go.ratingWays(book, shown.today),
                onEditions = { go.to(To.Editions(book.work)) },
                onNarrators = { go.to(To.Narrators(book.work)) },
                onSave = {
                    scope.launch {
                        withContext(NonCancellable) { model.save(it) }
                        if (isActive) go.to(To.Downloads)
                    }
                },
                onDownloads = { go.to(To.Downloads) },
                onFinished = { go.to(To.Finished(book.work)) },
                onAbout = { go.to(To.AboutBook(book)) },
                onMenu = { go.to(To.BookMenu(book.work)) },
                onBack = go::back
            )
        )
    }

    @Composable
    private fun Menu(work: Long, go: Go) {
        val model = viewModel { BookViewModel(parts, more, work) }
        val state by model.state.collectAsStateWithLifecycle()
        val scope = rememberCoroutineScope()
        val messages = LocalMessages.current
        val resources = LocalResources.current
        val undoText = stringResource(UiR.string.undo)
        // The reader may leave before it is done. It is done all the same, but then it leads nowhere.
        fun undoable(said: Int, how: suspend () -> Undo) {
            scope.launch {
                withContext(NonCancellable) {
                    val undo = how()
                    messages.undoable(resources.getString(said), undoText, undo::undo)
                }
                if (isActive) go.back()
            }
        }
        BookMenu(
            state ?: return,
            MenuTaps(
                onDevices = { go.to(To.Devices(work)) },
                onAddToList = { go.to(To.AddToList(listOf(BookRef.Yours(work)))) },
                onFinish = { finished ->
                    if (finished) {
                        scope.launch {
                            withContext(NonCancellable) { model.finish(true) }
                            if (isActive) go.to(To.Finished(work))
                        }
                    } else {
                        undoable(R.string.was_unfinished) { model.finish(false) }
                    }
                },
                onTime = { go.to(To.TimeByBook(work)) },
                onEditions = { go.to(To.Editions(work)) },
                onRefuse = { not ->
                    undoable(if (not) R.string.was_refused else R.string.was_allowed) { model.refuse(not) }
                },
                onRemove = { undoable(R.string.was_removed, model::removeFromPhone) }
            )
        )
    }

    @Composable
    private fun About(book: BookRef, go: Go) {
        val model = viewModel { AboutViewModel(parts, more, others, book) }
        val state by model.state.collectAsStateWithLifecycle()
        val scope = rememberCoroutineScope()
        val clipboard = LocalClipboard.current
        val messages = LocalMessages.current
        val resources = LocalResources.current
        AboutBookScreen(
            state ?: return,
            AboutTaps(
                onGenre = { go.to(To.BestOf(it)) },
                onAuthor = { go.to(To.Author(it)) },
                onCopy = { text ->
                    scope.launch {
                        clipboard.setClipEntry(ClipData.newPlainText(text, text).toClipEntry())
                        messages.say(resources.getString(R.string.copied, text))
                    }
                },
                onAlike = { alike ->
                    scope.launch {
                        val ref = alike.work?.let(BookRef::Yours)
                            ?: alike.known?.let { BookRef.Elsewhere(others.remember(it.toOther())) }
                        ref?.let { go.to(To.Book(it)) }
                    }
                },
                onBack = go::back
            )
        )
    }

    @Composable
    private fun Editions(work: Long, go: Go) {
        val model = viewModel { EditionsViewModel(parts, more, work) }
        val state by model.state.collectAsStateWithLifecycle()
        val scope = rememberCoroutineScope()
        val shown = state ?: return
        EditionsScreen(
            shown,
            onOpen = {
                go.to(if (it.isAudio) To.Player(work, copy = it.id) else To.Read(work, copy = it.id))
            },
            onGet = { toGet ->
                scope.launch { go.to(To.Book(BookRef.Elsewhere(others.remember(toGet.toOther(shown.work))))) }
            },
            onBack = go::back
        )
    }
}

/** One edition in one shop is a book of its own: the same work may be there in several. */
private fun ToGet.toOther(work: Work) = Other(
    key = offer.address,
    title = offer.title ?: work.title,
    author = work.author,
    series = work.series,
    seriesNumber = work.seriesNumber,
    language = work.language.takeIf { audio }
)
