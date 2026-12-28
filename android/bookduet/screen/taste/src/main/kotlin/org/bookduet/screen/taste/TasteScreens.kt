package org.bookduet.screen.taste

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.paging.compose.collectAsLazyPagingItems
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import org.bookduet.library.Undo
import org.bookduet.library.history.KeptOutBooks
import org.bookduet.nav.Go
import org.bookduet.nav.Screens
import org.bookduet.nav.To
import org.bookduet.store.KeptOut
import org.bookduet.store.KeptOutRow
import org.bookduet.store.Taste
import org.bookduet.ui.LocalMessages
import org.bookduet.ui.R as UiR

/** The way each model is made. */
@Inject
class TasteModels(
    val taste: () -> TasteModel,
    val add: AddTasteModel.Factory,
    val liked: () -> LikedModel,
    val keptOut: () -> KeptOutModel
)

/** What the reader likes and doesn't. */
@ContributesIntoSet(AppScope::class)
@Inject
class TasteScreens(private val models: TasteModels) : Screens {

    override fun EntryProviderScope<To>.screens(go: Go) {
        entry<To.Taste> { Taste(viewModel { models.taste() }, go) }
        entry<To.AddTaste> { place ->
            val genres = stringArrayResource(R.array.genres_to_choose).toList()
            val found = stringArrayResource(R.array.genres_to_find).toList()
            Add(viewModel { models.add.of(place.liked, genres, found) }, go)
        }
        entry<To.LikedBooks> { Liked(viewModel { models.liked() }, go) }
        entry<To.NotMyTaste> { NotMine(viewModel { models.keptOut() }, go) }
    }
}

@Composable
private fun Taste(model: TasteModel, go: Go) {
    val shown by model.shown.collectAsStateWithLifecycle()
    val messages = LocalMessages.current
    val removed = stringResource(R.string.taste_removed)
    val undo = stringResource(UiR.string.undo)
    TasteScreen(
        shown ?: return,
        object : TasteActions {
            override fun words(text: String) = model.words(text)
            override fun popular(much: Int) = model.popular(much)
            override fun remove(taste: Taste) {
                model.remove(taste)
                messages.undoable(removed.format(taste.name), undo) { model.putBack(taste) }
            }
            override fun add(liked: Boolean) = go.to(To.AddTaste(liked))
            override fun bring() = go.to(To.BringHistory)
            override fun keptOut() = go.to(To.NotMyTaste)
            override fun back() = go.back()
        }
    )
}

@Composable
private fun Add(model: AddTasteModel, go: Go) {
    val shown by model.shown.collectAsStateWithLifecycle()
    AddTasteScreen(
        shown,
        object : AddTasteActions {
            override fun likes(liked: Boolean) = model.likes(liked)
            override fun find(text: String) = model.type(text)
            override fun tap(one: Choosable) = model.tap(one)
            override fun back() = go.back()
        }
    )
}

@Composable
private fun Liked(model: LikedModel, go: Go) {
    val shown by model.shown.collectAsStateWithLifecycle()
    LikedScreen(
        shown,
        object : LikedActions {
            override fun find(text: String) {
                model.text.value = text
            }
            override fun tap(book: BookToPick) = model.tap(book)
            override fun describe() = go.to(To.Taste)
            override fun done() = go.to(To.Taste)
            override fun back() = go.back()
        }
    )
}

@Composable
private fun NotMine(model: KeptOutModel, go: Go) {
    val shown by model.shown.collectAsStateWithLifecycle()
    val text by model.text.collectAsStateWithLifecycle()
    val author by model.openAuthor.collectAsStateWithLifecycle()
    val opened by model.opened.collectAsStateWithLifecycle()
    val messages = LocalMessages.current
    val isBack = stringResource(R.string.out_is_back)
    val neverOpened = stringResource(R.string.counts_never)
    val rowsBack = stringResource(R.string.out_rows_back)
    val undo = stringResource(UiR.string.undo)
    fun back(name: String, what: suspend KeptOutBooks.() -> Undo) =
        model.bringBack(what) { undone -> messages.undoable(isBack.format(name), undo) { undone.undo() } }
    KeptOutScreen(
        shown ?: return,
        model.rows.collectAsLazyPagingItems(),
        text,
        author to opened,
        model.neverOpened.collectAsLazyPagingItems(),
        object : KeptOutActions {
            override fun find(text: String) {
                model.text.value = text
            }
            override fun openAuthor(row: KeptOutRow) {
                model.openAuthor.value = row.author.takeIf { it != model.openAuthor.value }
            }
            override fun openNeverOpened() {
                model.neverOpenedIsOpen.value = !model.neverOpenedIsOpen.value
            }
            override fun open(book: KeptOut) = model.open(book, go::to)
            override fun bringBack(book: KeptOut) = back(book.title) { bringBack(book) }
            override fun bringBackAuthor(author: String) = back(author) { bringBackAuthor(author) }
            override fun bringBackNeverOpened() = back(neverOpened) { bringBackNeverOpened() }
            override fun bringBackRows() =
                model.bringBackRows { undone -> messages.undoable(rowsBack, undo) { undone.undo() } }
            override fun back() = go.back()
        }
    )
}
