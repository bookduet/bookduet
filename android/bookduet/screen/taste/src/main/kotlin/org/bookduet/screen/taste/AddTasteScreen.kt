package org.bookduet.screen.taste

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.bookduet.library.Country
import org.bookduet.server.Advice
import org.bookduet.server.Found
import org.bookduet.store.PastBooks
import org.bookduet.store.Taste
import org.bookduet.store.TasteKind
import org.bookduet.store.Tastes
import org.bookduet.store.plainText
import org.bookduet.ui.Chips
import org.bookduet.ui.Heading
import org.bookduet.ui.MainButton
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.SearchField
import org.bookduet.ui.Side

data class AddTasteShown(
    val text: String = "",
    val found: List<Taste> = emptyList(),
    val chosen: Set<Taste> = emptySet()
)

@OptIn(ExperimentalCoroutinesApi::class)
@AssistedInject
class AddTasteModel(
    @Assisted private val liked: Boolean,
    /** The genres everybody knows, which are among the app's texts. */
    @Assisted private val knownGenres: List<String>,
    private val tastes: Tastes,
    private val books: PastBooks,
    private val advice: Advice,
    private val country: Country
) : ViewModel() {
    private val text = MutableStateFlow("")
    private val chosen = MutableStateFlow(emptySet<Taste>())

    private val found = text.flatMapLatest { typed ->
        if (typed.isBlank()) flowOf(emptyList()) else find(typed.trim()).onStart { delay(TypingMillis) }
    }

    val shown: StateFlow<AddTasteShown> = combine(text, found, chosen, ::AddTasteShown)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(StaysMillis), AddTasteShown())

    fun type(typed: String) {
        text.value = typed.take(LongestTaste)
    }

    /** What the phone knows, and then with what the server does. */
    private fun find(typed: String): Flow<List<Taste>> = flow {
        emit(found(typed, null))
        emitAll(advice.search(typed, country.now.first(), Country.languages()).map { found(typed, it.what) })
    }

    private suspend fun found(typed: String, known: Found?): List<Taste> {
        val plain = plainText(typed)
        fun fits(name: String) = " ${plainText(name)}".contains(" $plain")
        val own = books.genresWith(typed.lowercase(), typed.lowercase().replaceFirstChar(Char::uppercase))
        val genres = (knownGenres + own.flatMap { it.lines() }).filter { it.isNotBlank() && fits(it) }
        val authors = books.authorsWith(plain, MostOfAKind) + known?.authors.orEmpty().map { it.name }
        // Anything can be a theme, so what was typed is always one.
        val themes = known?.books.orEmpty().flatMap { it.themes } + typed
        return of(TasteKind.Genre, genres) + of(TasteKind.Author, authors) + of(TasteKind.Theme, themes)
    }

    private fun of(kind: TasteKind, names: List<String>) =
        names.distinctBy(::plainText).take(MostOfAKind).map { Taste(kind = kind, name = it, liked = liked) }

    fun tap(taste: Taste) {
        chosen.value = chosen.value.let { if (taste in it) it - taste else it + taste }
    }

    fun add(then: () -> Unit) {
        viewModelScope.launch {
            chosen.value.forEach { tastes.put(it) }
            then()
        }
    }

    @AssistedFactory
    fun interface Factory {
        fun of(liked: Boolean, knownGenres: List<String>): AddTasteModel
    }

    private companion object {
        const val MostOfAKind = 8
        const val LongestTaste = 60
    }
}

/** What one can do on G11. */
interface AddTasteActions {
    fun find(text: String)
    fun tap(taste: Taste)
    fun add()
    fun back()
}

@Composable
fun AddTasteScreen(liked: Boolean, shown: AddTasteShown, does: AddTasteActions) {
    Page(
        "G11",
        stringResource(if (liked) R.string.taste_like else R.string.taste_never),
        does::back,
        bottom = {
            MainButton(
                stringResource(R.string.add_count, shown.chosen.size),
                does::add,
                enabled = shown.chosen.isNotEmpty()
            )
        }
    ) {
        item {
            SearchField(
                shown.text,
                stringResource(R.string.add_find),
                does::find,
                Modifier.padding(horizontal = Side, vertical = 8.dp)
            )
            if (shown.text.isBlank()) {
                Note(stringResource(if (liked) R.string.add_liked_hint else R.string.add_never_hint))
            }
        }
        TasteKind.entries.forEach { kind ->
            // What was chosen stays when something else is typed.
            val here = (shown.found + shown.chosen).distinct().filter { it.kind == kind }
            if (here.isNotEmpty()) {
                item(key = kind) {
                    Heading(kindName(kind))
                    Chips(here, shown.chosen, { it.name }, does::tap, wrap = true)
                }
            }
        }
    }
}

@Composable
private fun kindName(kind: TasteKind) = stringResource(
    when (kind) {
        TasteKind.Genre -> R.string.add_genres
        TasteKind.Author -> R.string.add_authors
        TasteKind.Theme -> R.string.add_themes
    }
)
