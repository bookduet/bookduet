package org.bookduet.screen.reader.book

import org.bookduet.library.ShelfBook
import org.bookduet.file.Why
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
    /** Whether it is known how long the book is and where its chapters start. */
    val isMeasured: Boolean = false,
    val cameFrom: CameFrom? = null
) {
    val chapter: Chapter? get() = spot?.let(chapters::current)?.let(chapters::get)

    /** The copy whose file is here, whether it is kept or not. */
    val openCopy: Long? get() = copy?.id.takeIf { stage == Stage.Open }
    val page: Int? get() = spot?.let { length?.page(it.start) }

    /** Where the reader can go back to after a leap, unless that led to the same page. */
    val wayBack: Place? get() = cameFrom?.place?.takeIf { isMeasured && spot != null && pageOf(it) != page }

    /** The page of [place], which may be from a device that counts others. */
    fun pageOf(place: Place): Int? = length?.page(place.fraction) ?: place.page

    sealed interface Stage {
        data object Opening : Stage

        data object Open : Stage

        data class Failed(val why: Why) : Stage
    }
}

/** Where the reader leapt from, until they have turned a few pages where they are now. */
data class CameFrom(val place: Place, private val turns: Int = 0) {
    internal val isNew: Boolean get() = turns == 0

    internal fun turned(): CameFrom? = copy(turns = turns + 1).takeIf { it.turns < AFewPages }

    private companion object {
        const val AFewPages = 3
    }
}

/** A search in the book, and what it has found so far. */
data class Finding(val text: String = "", val hits: List<Hit> = emptyList(), val total: Int? = null) {
    /** [at] is how far into the book it is, once the page has looked. */
    data class Hit(val cfi: String, val before: String, val found: String, val after: String, val at: Double? = null)
}
