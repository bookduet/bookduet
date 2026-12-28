package org.bookduet.suggestions

import android.os.LocaleList
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.bookduet.library.Country
import org.bookduet.library.history.isForChildren
import org.bookduet.sources.Genre
import org.bookduet.sources.broadGenre
import org.bookduet.store.Books
import org.bookduet.store.Nexts
import org.bookduet.store.TasteKind
import org.bookduet.store.Tastes

/** What the reader reads, and in which languages and country, as well as the phone can tell without asking. */
@Inject
class ReadersWays(books: Books, nexts: Nexts, tastes: Tastes, country: Country) {
    val country: Flow<String> = country.now

    /** Those of most of their books, and the phone's. */
    val languages: Flow<List<String>> =
        books.languages().map { all -> (all.take(MostLanguages) + ofPhone()).distinct() }.distinctUntilChanged()

    /** As the books have them: two may be kinds of the same. */
    private val everyRead = nexts.genresRead(LookBack).map { read ->
        read.flatMap { it.lines() }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
    }

    /** Those of most of what they read, each once. */
    val read: Flow<List<String>> =
        everyRead.map { read -> read.distinctBy { broadGenre(it).lowercase() } }.distinctUntilChanged()

    /** Those they said they like, then those they read most. Never one they said they don't. */
    val genres: Flow<List<String>> = combine(tastes.all(), read) { tastes, read ->
        val (liked, never) = tastes.filter { it.kind == TasteKind.Genre }.partition { it.liked }
        val notThese = never.map { it.name.lowercase() }.toSet()
        (liked.map { it.name } + read.filter { it.lowercase() !in notThese && broadGenre(it).lowercase() !in notThese })
            .distinctBy { broadGenre(it).lowercase() }.take(MostGenres)
    }.distinctUntilChanged()

    /** The genres and authors they never want to see, in small letters. */
    val never: Flow<Set<String>> = tastes.all()
        .map { all -> all.filter { !it.liked }.map { it.name.lowercase() }.toSet() }.distinctUntilChanged()

    /**
     * Whether books for children are among those they like or read most, and not what they never want to see. Those for
     * teenagers don't count.
     */
    val children: Flow<Boolean> = combine(tastes.all(), everyRead) { tastes, read ->
        val said = tastes.filter { it.kind == TasteKind.Genre && isForChildren(it.name) }
        val most = read.filter { isForChildren(it) || Genre.of(it) != Genre.Children }
            .distinctBy { broadGenre(it).lowercase() }.take(MostGenres)
        said.any { it.liked } || (said.isEmpty() && most.any(::isForChildren))
    }.distinctUntilChanged()

    private fun ofPhone() = LocaleList.getDefault().let { all -> List(all.size()) { all[it].language } }

    private companion object {
        /** A large library has a few books in many languages. */
        const val MostLanguages = 3
        const val LookBack = 300
        const val MostGenres = 8
    }
}
