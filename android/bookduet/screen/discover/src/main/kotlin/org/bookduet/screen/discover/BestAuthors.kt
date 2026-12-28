package org.bookduet.screen.discover

import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.Clock
import java.time.LocalDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import org.bookduet.library.Shelf
import org.bookduet.library.Shown
import org.bookduet.nav.To
import org.bookduet.server.Advice
import org.bookduet.server.Asked
import org.bookduet.server.Authors
import org.bookduet.server.KnownAuthor
import org.bookduet.server.asked
import org.bookduet.suggestions.ReadersWays
import org.bookduet.ui.Chips
import org.bookduet.ui.GoRow
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.R as UiR
import org.bookduet.ui.numberText
import org.bookduet.ui.scoreText

/** An author and how many of their books the reader has. */
data class AuthorAtHand(val author: KnownAuthor, val yours: Int)

data class AuthorsState(
    val genres: List<String> = emptyList(),
    /** Null for all of the reader's genres. */
    val genre: String? = null,
    val authors: List<AuthorAtHand> = emptyList(),
    val there: Boolean = true,
    val busy: Boolean = true,
    val failed: Boolean = false,
    val since: Long? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class BestAuthorsModel(
    private val advice: Advice,
    private val shelf: Shelf,
    ways: ReadersWays,
    private val clock: Clock
) : ViewModel() {
    private val open = MutableStateFlow<String?>(null)
    private val tries = MutableStateFlow(0)
    val today: LocalDate get() = LocalDate.now(clock)

    val state: StateFlow<AuthorsState> =
        combine(open, ways.genres, advice.there, tries) { open, genres, there, _ -> Triple(open, genres, there) }
            .flatMapLatest { (open, genres, there) ->
                val state = AuthorsState(genres, open, there = there)
                if (!there) return@flatMapLatest flowOf(state.copy(busy = false))
                best(open?.let(::listOf) ?: genres.take(MostGenres).ifEmpty { listOf(null) }).map { answers ->
                    state.copy(
                        authors = together(answers).map { AuthorAtHand(it, yours(it.name)) },
                        busy = answers.any { it.busy },
                        failed = answers.all { it.failed },
                        since = answers.mapNotNull { it.told }.filter { it.old }.minOfOrNull { it.at }
                    )
                }
            }.stateIn(viewModelScope, whileShown, AuthorsState())

    fun open(genre: String?) {
        open.value = genre
    }

    fun again() = tries.update { it + 1 }

    private fun best(genres: List<String?>): Flow<List<Asked<Authors>>> =
        combine(genres.map { advice.authors(it).asked() }) { it.toList() }

    /** Of who is in the lists of several genres, the one that knows the most of their books. */
    private fun together(answers: List<Asked<Authors>>): List<KnownAuthor> =
        answers.flatMap { it.what?.authors.orEmpty() }
            .groupBy { it.name }.values.map { same -> same.maxBy { it.books } }
            .sortedWith(compareByDescending<KnownAuthor> { it.worth }.thenByDescending { it.score })

    private suspend fun yours(name: String): Int = shelf.count(Shown(author = name)).first()

    private companion object {
        const val MostGenres = 3
    }
}

/** C11 */
@Composable
internal fun BestAuthorsScreen(
    state: AuthorsState,
    today: LocalDate,
    onGenre: (String?) -> Unit,
    go: (To) -> Unit,
    onAgain: () -> Unit,
    onBack: () -> Unit
) = Page("C11", stringResource(R.string.best_authors), onBack, actions = { FilterAction(state.genre, go) }) {
    item(key = "genres") {
        Chips(
            listOf(null) + state.genres,
            setOf(state.genre),
            { it ?: stringResource(R.string.your_genres) },
            onGenre
        )
    }
    items(state.authors, key = { "author ${it.author.name}" }) { (author, yours) ->
        GoRow(author.name, { go(To.Author(author.name)) }, text = textOf(author, yours), icon = UiR.drawable.ic_person)
    }
    when {
        state.busy && state.authors.isEmpty() -> item(key = "waiting") { Waiting() }
        state.authors.isNotEmpty() -> item(key = "averaged") { Note(stringResource(R.string.averaged)) }
        state.there && !state.failed -> item(key = "none") { Note(stringResource(R.string.authors_none)) }
    }
    item(key = "server") { ServerNote(state.there, state.failed, state.since, today, go, onAgain) }
}

@Composable
private fun textOf(author: KnownAuthor, yours: Int): String {
    val score = author.score ?: return stringResource(R.string.yours_count, numberText(yours))
    return pluralStringResource(
        R.plurals.author_score,
        author.books,
        scoreText(score),
        numberText(author.books),
        numberText(yours)
    )
}
