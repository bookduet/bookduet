package org.bookduet.screen.reader.book

import org.bookduet.library.ShelfBook
import org.bookduet.screen.reader.file.Why
import org.bookduet.store.Copy
import org.bookduet.store.Place

/** An open book as every screen about it sees it. */
data class BookNow(
    val book: ShelfBook? = null,
    /** The one that is open. */
    val copy: Copy? = null,
    val stage: Stage = Stage.Opening,
    /** Each page is a picture: a comic, or a PDF. */
    val pictures: Boolean = false,
    val rightToLeft: Boolean = false,
    val chapters: List<Chapter> = emptyList(),
    val spot: Spot? = null,
    val length: Length? = null,
    /** How many pages are side by side. */
    val columns: Int = 1,
    /** Where another device is further, until the reader has said what to do about it. */
    val elsewhere: Place? = null,
    /** Where the reader was when something else led them to another place in the book, until they know the way back. */
    val cameFrom: Place? = null,
    /** Whether it is known how long the book is and where its chapters start. */
    val isMeasured: Boolean = false
) {
    val chapter: Chapter? get() = spot?.let(chapters::current)?.let(chapters::get)
    val page: Int? get() = spot?.let { length?.page(it.start) }

    /** The page of [place], which may be from a device that counts others. */
    fun pageOf(place: Place): Int? = length?.page(place.fraction) ?: place.page

    sealed interface Stage {
        data object Opening : Stage

        data object Open : Stage

        data class Failed(val why: Why) : Stage
    }
}

/** A search in the book, and what it has found so far. */
data class Finding(val text: String = "", val hits: List<Hit> = emptyList(), val total: Int? = null) {
    /** [at] is how far into the book it is, once the page has looked. */
    data class Hit(val cfi: String, val before: String, val found: String, val after: String, val at: Double? = null)
}
