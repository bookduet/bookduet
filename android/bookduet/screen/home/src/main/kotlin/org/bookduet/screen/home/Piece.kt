package org.bookduet.screen.home

import org.bookduet.library.Hearing
import org.bookduet.library.NextPart
import org.bookduet.library.ShelfBook
import org.bookduet.nav.To
import org.bookduet.store.Mark
import org.bookduet.suggestions.Suggestion
import org.bookduet.suggestions.SuggestionRow

/** Something that Home shows. */
sealed interface Piece {
    /** For the list on the screen: the same while what is in it changes. */
    val key: String

    /** The book to go on with, and [others] that are open too. [hearing] is null until it is known. */
    data class GoOn(val book: ShelfBook, val hearing: Hearing?, val others: List<ShelfBook> = emptyList()) : Piece {
        override val key get() = "go on"
    }

    /**
     * The last seven days, the oldest first, and how far the reader is with this year's books. A [goal] of 0 is none.
     */
    data class Week(val millis: Long, val days: List<Boolean>, val finished: Int, val goal: Int, val year: Int) :
        Piece {
        override val key get() = "week"
    }

    data class Pick(val books: List<Suggestion>, val likedBy: Map<String, Int>) : Piece {
        override val key get() = "pick"
    }

    data class Series(val parts: List<NextPart>) : Piece {
        override val key get() = "series"
    }

    /** A row of covers. [row] is what Discover calls it, which can say why a book is in it. [all] leads to the rest. */
    data class Row(
        val part: HomePart,
        val books: List<Suggestion>,
        val row: SuggestionRow? = null,
        val all: To? = null
    ) : Piece {
        override val key get() = "$part ${row?.id.orEmpty()}"
    }

    data class Passage(val mark: Mark, val title: String) : Piece {
        override val key get() = "passage"
    }
}

/** How many books are left in a row at least when those that are further up are taken out. */
private const val Enough = 4

/** Of a row that long, these are seen without scrolling. */
private const val InSight = 4

/** These say what there is, and not what to read next: they are never short of a book. */
private val Whole = setOf(HomePart.Saved, HomePart.Wanted, HomePart.Added)

/** Leaves out of a row what is in sight above it, as long as enough others are left. */
internal fun List<Piece>.eachOnce(): List<Piece> {
    val seen = mutableSetOf<String>()
    return map { piece ->
        when (piece) {
            is Piece.GoOn -> piece.also { seen += (piece.others + piece.book).map { "work ${it.work.id}" } }
            is Piece.Series -> piece.also { seen += piece.parts.map { "work ${it.book.work.id}" } }
            is Piece.Row -> {
                val left = piece.books.filter { it.key !in seen }
                    .takeIf { it.size >= Enough && piece.part !in Whole } ?: piece.books
                seen += left.take(InSight).map { it.key }
                piece.copy(books = left)
            }
            is Piece.Week, is Piece.Pick, is Piece.Passage -> piece
        }
    }
}
