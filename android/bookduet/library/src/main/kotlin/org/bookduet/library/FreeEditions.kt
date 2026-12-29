package org.bookduet.library

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.bookduet.store.AudioFormats
import org.bookduet.store.samenessOf

/** One book in the free libraries: its texts, the best made first, and its readings. */
data class FreeEditions(
    val texts: List<FreeBook> = emptyList(),
    val readings: List<FreeBook> = emptyList(),
    val busy: Boolean = true,
    val failed: Boolean = false
) {
    val any: Boolean get() = texts.isNotEmpty() || readings.isNotEmpty()
    val authorDied: Int? get() = (texts + readings).firstNotNullOfOrNull { it.found.authorDied }
}

/**
 * What the free libraries have of a book, and nothing that only sounds like it. [key] is what the phone remembers it by
 * when it came from there. With [audio] only its readings or its texts are asked for. What is known to be
 * in another language than [language] is left out.
 */
fun FreeBooks.editionsOf(
    title: String,
    author: String,
    key: String? = null,
    audio: Boolean? = null,
    language: String? = null
): Flow<FreeEditions> {
    val same = samenessOf(title, author)
    val own = language?.let(::shortLanguage)
    fun fits(book: FreeBook) =
        own == null || book.found.language?.let(::shortLanguage).let { it == null || it == own }
    return find(title, audio = audio).map { found ->
        val (readings, texts) = found.books.filter { it.key == key || (same != null && it.same == same) }
            .filter(::fits).distinctBy { it.key }.partition { it.audio }
        FreeEditions(
            texts.sortedBy { it.edition == null },
            readings.sortedByDescending { it.key == key },
            found.waiting > 0,
            found.failed > 0
        )
    }
}

/** What its library says of how it is made: "Best typesetting". */
val FreeBook.edition: String? get() = found.files.firstNotNullOfOrNull { it.edition }

/** The format the reader gets: the one that adapts to every page, when there is a choice. */
val FreeBook.format: String get() = found.files.map { it.format }.filter { it !in AudioFormats }
    .let { all -> all.find { it == "epub" } ?: all.firstOrNull() }.orEmpty()

val FreeBook.minutes: Int? get() = found.minutes ?: found.files.mapNotNull { it.minutes }.maxOrNull()
