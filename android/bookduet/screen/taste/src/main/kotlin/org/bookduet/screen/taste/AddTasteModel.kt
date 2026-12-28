package org.bookduet.screen.taste

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.scan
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
import org.bookduet.suggestions.ReadersWays

/** Something to choose, by any way of writing it. */
data class Choosable(val kind: TasteKind, val name: String) {
    val plain: Pair<TasteKind, String> get() = kind to plainText(name)
}

/** What stands together under one heading. */
enum class Group { ReadMost, AllGenres, AuthorsReadMost, Genres, Authors, Themes }

data class AddTasteShown(
    /** Whether a tap says that the reader likes it, or that they never want to see it. */
    val liked: Boolean,
    val text: String = "",
    val groups: Map<Group, List<Choosable>> = emptyMap(),
    /** Those that a tap has said so of, by their plain names. */
    val chosen: Set<Pair<TasteKind, String>> = emptySet()
)

/** What one can do on G11 and G13. */
interface AddTasteActions {
    fun likes(liked: Boolean)
    fun find(text: String)
    fun tap(one: Choosable)
    fun back()
}

/** What the phone lets the reader choose from. */
@Inject
class Choices(val past: PastBooks, val ways: ReadersWays)

@OptIn(ExperimentalCoroutinesApi::class)
@AssistedInject
class AddTasteModel(
    @Assisted liked: Boolean,
    /** The genres everybody knows, which are among the app's texts. The others are only found by their names. */
    @Assisted private val genres: List<String>,
    @Assisted private val foundGenres: List<String>,
    private val tastes: Tastes,
    private val choices: Choices,
    private val advice: Advice,
    private val country: Country
) : ViewModel() {
    private val liked = MutableStateFlow(liked)
    private val text = MutableStateFlow("")

    private val groups = text.flatMapLatest { typed ->
        if (typed.isBlank()) offered() else find(typed.trim()).onStart { delay(TypingMillis) }
    }

    val shown: StateFlow<AddTasteShown> = combine(this.liked, text, groups, tastes.all()) { liked, typed, groups, all ->
        AddTasteShown(liked, typed, groups, all.filter { it.liked == liked }.map { it.choosable().plain }.toSet())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(StaysMillis), AddTasteShown(liked))

    fun likes(liked: Boolean) {
        this.liked.value = liked
    }

    fun type(typed: String) {
        text.value = typed.take(LongestTaste)
    }

    /** Says so of [one], or no longer. What is liked can't be refused as well, so the last one that was said counts. */
    fun tap(one: Choosable) {
        viewModelScope.launch {
            val same = tastes.all().first().filter { it.choosable().plain == one.plain }
            same.forEach { tastes.delete(it.kind, it.name) }
            if (same.none { it.liked == liked.value }) {
                tastes.put(Taste(kind = one.kind, name = one.name, liked = liked.value))
            }
        }
    }

    /** What was chosen before is there too, and stays when it is let go, so that nothing moves under the finger. */
    private fun offered(): Flow<Map<Group, List<Choosable>>> = combine(
        choices.ways.read,
        choices.past.authorsRead(MostOfAKind),
        tastes.all().scan(emptyList<Choosable>()) { had, now -> had + now.map { it.choosable() } }.drop(1)
    ) { read, authors, chosen ->
        val mostRead = read.take(MostOfAKind).map { Choosable(TasteKind.Genre, it) }
        val readAuthors = authors.map { Choosable(TasteKind.Author, it) }
        val all = this.genres.map { Choosable(TasteKind.Genre, it) } + chosen.filter { it.kind == TasteKind.Genre }
        groupsOf(
            Group.ReadMost to mostRead,
            Group.AllGenres to all.filter { one -> mostRead.none { it.plain == one.plain } },
            Group.AuthorsReadMost to readAuthors + chosen.filter { it.kind == TasteKind.Author },
            Group.Themes to chosen.filter { it.kind == TasteKind.Theme }
        )
    }

    /** What the phone knows, and then with what the server does. */
    private fun find(typed: String): Flow<Map<Group, List<Choosable>>> = flow {
        emit(found(typed, null))
        emitAll(advice.search(typed, country.now.first(), Country.languages()).map { found(typed, it.what) })
    }

    private suspend fun found(typed: String, known: Found?): Map<Group, List<Choosable>> {
        val plain = plainText(typed)
        val own = choices.past.genresWith(typed.lowercase(), typed.lowercase().replaceFirstChar(Char::uppercase))
        val genres = (this.genres + foundGenres + own.flatMap { it.lines() })
            .filter { it.isNotBlank() && " ${plainText(it)}".contains(" $plain") }
        val authors = choices.past.authorsWith(plain, MostOfAKind) + known?.authors.orEmpty().map { it.name }
        // Anything can be a theme, so what was typed is always one.
        val themes = known?.books.orEmpty().flatMap { it.themes } + typed
        return groupsOf(
            Group.Genres to genres.map { Choosable(TasteKind.Genre, it) },
            Group.Authors to authors.map { Choosable(TasteKind.Author, it) },
            Group.Themes to themes.map { Choosable(TasteKind.Theme, it) }
        ).mapValues { it.value.take(MostOfAKind) }
    }

    private fun groupsOf(vararg groups: Pair<Group, List<Choosable>>) =
        groups.toMap().mapValues { (_, all) -> all.distinctBy { it.plain } }.filterValues { it.isNotEmpty() }

    private fun Taste.choosable() = Choosable(kind, name)

    @AssistedFactory
    fun interface Factory {
        fun of(liked: Boolean, genres: List<String>, foundGenres: List<String>): AddTasteModel
    }

    private companion object {
        const val MostOfAKind = 8
        const val LongestTaste = 60
    }
}
