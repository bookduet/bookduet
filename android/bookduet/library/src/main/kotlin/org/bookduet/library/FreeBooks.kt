package org.bookduet.library

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.time.Clock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapMerge
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.runningFold
import org.bookduet.sources.Catalogue
import org.bookduet.sources.Genre
import org.bookduet.sources.SourceKind
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.Sources
import org.bookduet.store.AudioFormats
import org.bookduet.store.Books
import org.bookduet.store.Connected
import org.bookduet.store.Copy
import org.bookduet.store.FoundBook
import org.bookduet.store.Other
import org.bookduet.store.samenessOf

/** A book of one of the free [library]s, before the reader has it. */
data class FreeBook(val library: Connected, val found: FoundBook) {
    val audio: Boolean get() = found.files.all { it.format in AudioFormats }

    /** What the phone remembers it by among the books the reader doesn't have. */
    val key: String get() = "$Free${library.id} ${found.key}"

    /** The same in every library, as in [org.bookduet.store.Work.same]. */
    val same: String get() = samenessOf(found.title, found.author) ?: "${library.id} ${found.key}"

    fun toOther() = Other(
        key = key,
        title = found.title,
        author = found.author,
        series = found.series,
        seriesNumber = found.seriesNumber,
        language = found.language,
        cover = found.cover,
        free = true
    )

    companion object {
        /** How the [key] of every such book begins. */
        const val Free = "free "
    }
}

/** What the free libraries answered so far: [waiting] of them didn't yet, and [failed] couldn't. */
data class FoundFree(val books: List<FreeBook> = emptyList(), val waiting: Int = 0, val failed: Int = 0)

/** The free libraries the reader keeps on, asked as if they were one. */
@SingleIn(AppScope::class)
@Inject
class FreeBooks(private val sources: Sources, private val books: Books, private val clock: Clock) {

    val libraries: Flow<List<Connected>> = sources.connected
        .map { all -> all.filter { kindOf(it)?.shown?.group == SourceKind.Group.Free } }.distinctUntilChanged()

    /**
     * Asks every library, and says what there is each time one answers: what is on the screen stays where it is.
     * [text] empty asks for what is worth showing first.
     */
    fun find(text: String, language: String? = null, audio: Boolean? = null, limit: Int = Some): Flow<FoundFree> =
        ask { it.find(text, language, audio, limit) }

    /** The same for the books of [genre]. */
    fun ofGenre(genre: Genre, language: String?, audio: Boolean?, limit: Int): Flow<FoundFree> =
        ask { it.ofGenre(genre, language, audio, limit) }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun ask(question: suspend (Catalogue) -> List<FoundBook>): Flow<FoundFree> = flow {
        val all = libraries.first().sortedBy { kindOf(it)?.shown?.place }
            .mapNotNull { library -> catalogueOf(library)?.let { library to it } }
        val answers = all.asFlow().flatMapMerge { (library, catalogue) ->
            flow {
                val found = try {
                    question(catalogue)
                } catch (_: SourceProblem) {
                    null
                }
                emit(found?.filter { it.files.isNotEmpty() }?.map { FreeBook(library, it) })
            }
        }
        answers.runningFold(FoundFree(waiting = all.size)) { before, found ->
            FoundFree(
                before.books + found.orEmpty(),
                before.waiting - 1,
                before.failed + if (found == null) 1 else 0
            )
        }.collect { emit(it) }
    }

    /** The copies of [some] books, which are one book, once they are in the reader's library. */
    suspend fun add(some: List<FreeBook>): List<Copy> {
        some.groupBy { it.library.id }.forEach { (library, found) ->
            books.add(library, found.map { it.found }, clock.millis())
        }
        return some.flatMap { books.copiesNamed(it.library.id, it.found.key) }
    }

    /** Takes [some] out again that the reader only looked at. */
    suspend fun leave(some: List<FreeBook>) = some.groupBy { it.library.id }.forEach { (library, found) ->
        books.dropUntouched(library, found.map { it.found.key })
    }

    private suspend fun catalogueOf(library: Connected): Catalogue? = sources.source(library.id)?.catalogue

    private fun kindOf(library: Connected) = sources.kinds.find { it.id == library.kind }

    companion object {
        /** What one library is asked for at a time. */
        const val Some = 30
    }
}

/**
 * How many years after its author's death a book is free in [country], for nearly all books. Null where that isn't how
 * it is counted, or isn't known for sure.
 */
@Suppress("MagicNumber") // Years, each as the law of its countries has it.
fun yearsUntilFree(country: String): Int? = when (country) {
    in setOf("GB", "IE", "DE", "AT", "CH", "FR", "IT", "PT", "NL", "BE", "LU", "DK", "SE", "NO", "FI", "IS") -> 70
    in setOf("PL", "CZ", "SK", "HU", "SI", "HR", "RO", "BG", "GR", "CY", "MT", "EE", "LV", "LT", "UA") -> 70
    in setOf("RU", "TR", "IL", "BR", "AR", "AU", "JP", "KR", "CA") -> 70
    in setOf("CN", "NZ", "ZA", "EG") -> 50
    "IN" -> 60
    // For who died before 1987, as everyone here did.
    "ES", "CO" -> 80
    "MX" -> 100
    else -> null
}
