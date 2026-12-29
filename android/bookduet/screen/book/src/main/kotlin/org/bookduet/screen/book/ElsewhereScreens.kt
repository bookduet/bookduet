package org.bookduet.screen.book

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import java.time.LocalDate
import kotlinx.coroutines.launch
import org.bookduet.library.Brought
import org.bookduet.library.Getting
import org.bookduet.nav.BookRef
import org.bookduet.nav.Go
import org.bookduet.nav.LocalOutside
import org.bookduet.nav.Screens
import org.bookduet.nav.To
import org.bookduet.ui.LocalMessages
import org.bookduet.ui.R as UiR

/** The pages of a book the reader doesn't have, and what is behind the score of any. */
@ContributesIntoSet(AppScope::class, binding = binding<Screens>())
@Inject
class ElsewhereScreens(
    private val parts: BookParts,
    private val more: BookAdvice,
    private val elsewhere: ElsewhereParts,
    private val getting: Getting
) : Screens {

    override fun EntryProviderScope<To>.screens(go: Go) {
        entry<To.Scores> { place ->
            val outside = LocalOutside.current
            val messages = LocalMessages.current
            val model = viewModel { ScoresModel(parts, more, elsewhere, place.book) }
            val state by model.state.collectAsStateWithLifecycle()
            ScoresScreen(
                state,
                ScoresTaps(
                    { if (!outside.open(it)) messages.say(it) },
                    model::rate,
                    model::again,
                    model::askAgain,
                    go.ratingWays(place.book, LocalDate.now(parts.clock)),
                    go::to,
                    go::back
                )
            )
        }
        entry<To.BackFromShop> { Back(it, go) }
    }

    /** D2, or D9 when it is free. */
    @Composable
    fun Book(book: BookRef.Elsewhere, go: Go) {
        val model = viewModel { ElsewhereModel(parts, more, elsewhere, book.id) }
        val state by model.state.collectAsStateWithLifecycle()
        val shown = state ?: return Busy()
        if (shown.other.free) Free(shown, model, go) else NotYours(shown, model, go)
    }

    @Composable
    private fun NotYours(state: ElsewhereState, model: ElsewhereModel, go: Go) {
        val book = BookRef.Elsewhere(state.other.id)
        val scope = rememberCoroutineScope()
        val messages = LocalMessages.current
        val undo = stringResource(UiR.string.undo)
        val added = stringResource(R.string.was_listed)
        val taken = stringResource(R.string.was_unlisted)
        val outside = LocalOutside.current
        ElsewhereScreen(
            state,
            LocalDate.now(parts.clock),
            ElsewhereTaps(
                rating = go.ratingWays(book, LocalDate.now(parts.clock)),
                onCountry = { go.to(To.Country) },
                onOffer = {
                    if (outside.open(it.address)) go.to(To.BackFromShop(book, it.name)) else messages.say(it.address)
                },
                onFree = {
                    scope.launch {
                        val free = state.free.texts.firstOrNull() ?: state.free.readings.first()
                        go.to(To.Book(BookRef.Elsewhere(elsewhere.others.remember(free.toOther()))))
                    }
                },
                onYours = { state.yours?.let { go.to(To.Book(BookRef.Yours(it.work.id))) } },
                onListed = { on ->
                    scope.launch {
                        val back = if (on) model.addToList() else model.takeFromList()
                        messages.undoable(if (on) added else taken, undo, back::undo)
                    }
                },
                onAbout = { go.to(To.AboutBook(book)) },
                onServer = { go.to(To.WhatServerAdds) },
                onAgain = model::again,
                onBack = go::back
            )
        )
    }

    @Composable
    private fun Free(state: ElsewhereState, model: ElsewhereModel, go: Go) {
        val scope = rememberCoroutineScope()
        var fetching by remember { mutableStateOf<Fetching?>(null) }
        // Readings that were only looked at on the page of the narrators don't stay in the library.
        LaunchedEffect(state.free.readings) { getting.leave(state.free.readings) }
        FreeBookScreen(
            state,
            fetching,
            LocalDate.now(parts.clock).year,
            FreeTaps(
                rating = go.ratingWays(BookRef.Elsewhere(state.other.id), LocalDate.now(parts.clock)),
                onRead = { text ->
                    scope.launch {
                        fetching = Fetching.Busy()
                        val work = getting.untilHere(text) { fetching = Fetching.Busy(it) }
                        fetching = if (work == null) Fetching.Failed else null
                        if (work != null) go.to(To.Read(work))
                    }
                },
                onOpen = { state.yours?.let { go.to(To.Read(it.work.id)) } },
                onReadings = { all ->
                    scope.launch { getting.look(all)?.let { go.to(To.Narrators(it)) } }
                },
                onGet = { reading ->
                    scope.launch {
                        getting.get(reading)
                        go.to(To.Downloads)
                    }
                },
                onAgain = model::again,
                onBack = go::back
            )
        )
    }

    @Composable
    private fun Back(place: To.BackFromShop, go: Go) {
        val model = viewModel { BackModel(parts, more, elsewhere, place.book) }
        val state by model.state.collectAsStateWithLifecycle()
        val scope = rememberCoroutineScope()
        val messages = LocalMessages.current
        val outside = LocalOutside.current
        val undo = stringResource(UiR.string.undo)
        val read = stringResource(R.string.was_read)
        val noBook = stringResource(R.string.no_book_in_file)
        var bringing by remember { mutableStateOf(false) }
        BackFromShopScreen(
            state ?: return,
            place.shop,
            bringing,
            BackTaps(
                onFile = {
                    scope.launch {
                        val file = outside.file("*/*") ?: return@launch
                        bringing = true
                        when (val brought = model.bring(file.address, file.name)) {
                            is Brought.Book -> go.instead(To.Book(BookRef.Yours(brought.work)))
                            is Brought.Refused -> go.instead(To.ProtectedFile(brought.source, brought.key))
                            Brought.NoBook -> messages.say(noBook)
                        }
                        bringing = false
                    }
                },
                onRead = {
                    scope.launch {
                        val back = model.read()
                        messages.undoable(read, undo, back::undo)
                        go.back()
                    }
                },
                onBack = go::back
            )
        )
    }
}
