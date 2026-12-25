package org.bookduet.screen.book

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.bookduet.library.FreeBook
import org.bookduet.library.FreeBooks
import org.bookduet.store.AudioFormats
import org.bookduet.store.Other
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

/** What the free libraries have of [book], and nothing that only sounds like it. */
internal fun FreeBooks.editionsOf(book: Other): Flow<FreeEditions> {
    val same = samenessOf(book.title, book.author)
    return find(book.title).map { found ->
        val (readings, texts) = found.books.filter { it.key == book.key || (same != null && it.same == same) }
            .distinctBy { it.key }.partition { it.audio }
        FreeEditions(
            texts.sortedBy { it.edition == null },
            readings.sortedByDescending { it.key == book.key },
            found.waiting > 0,
            found.failed > 0
        )
    }
}

/** What its library says of how it is made: "Best typesetting". */
internal val FreeBook.edition: String? get() = found.files.firstNotNullOfOrNull { it.edition }

/** The format the reader gets: the one that adapts to every page, when there is a choice. */
internal val FreeBook.format: String get() = found.files.map { it.format }.filter { it !in AudioFormats }
    .let { all -> all.find { it == "epub" } ?: all.firstOrNull() }.orEmpty()

internal val FreeBook.minutes: Int? get() = found.minutes ?: found.files.mapNotNull { it.minutes }.maxOrNull()
