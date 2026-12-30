package org.bookduet.sharing

import java.time.LocalDate
import org.bookduet.library.history.FoundPast
import org.bookduet.library.history.FoundSitting
import org.bookduet.library.history.KnownPast
import org.bookduet.server.SharedBook
import org.bookduet.store.plainText
import org.bookduet.store.samenessOf

/** By what one tells that it is the same book in another history. */
private val SharedBook.name get() = samenessOf(title, author) ?: plainText(title)

internal fun KnownPast.shared() = SharedBook(
    title = book.title,
    author = book.author,
    finished = book.finished,
    opened = book.opened,
    forChildren = forChildren,
    counts = counts,
    genres = book.genres.take(MostGenres),
    sittings = book.sittings.map { SharedBook.Sitting(it.startedAt, it.endedAt, it.millis, it.heard) },
    isbn = book.isbn?.takeIf { it.length <= LongestIsbn },
    series = book.series,
    startedOn = book.startedOn?.toString(),
    finishedOn = book.finishedOn?.toString(),
    stars = book.stars,
    minutes = book.minutes,
    key = key?.takeIf { it.isOfServer() }
)

/** A free library and a shop have names of their own for their books. */
internal fun String.isOfServer() = ServerKey.matches(this)

private val ServerKey = Regex("w\\d{1,18}")

internal fun SharedBook.known() = KnownPast(
    FoundPast(
        title = title,
        author = author,
        isbn = isbn,
        series = series,
        startedOn = startedOn?.let(LocalDate::parse),
        finishedOn = finishedOn?.let(LocalDate::parse),
        finished = finished,
        opened = opened,
        stars = stars,
        minutes = minutes,
        genres = genres,
        sittings = sittings.map { FoundSitting(it.startedAt, it.endedAt, it.millis, it.heard) }
    ),
    counts,
    forChildren,
    key
)

/** Both have changed the same history: every book of either, and of one that both have what this one says first. */
internal fun List<SharedBook>.with(others: List<SharedBook>): List<SharedBook> {
    val theirs = others.associateBy { it.name }
    val mine = associateBy { it.name }
    return mine.map { (name, book) -> theirs[name]?.let(book::with) ?: book } + (theirs - mine.keys).values
}

private fun SharedBook.with(other: SharedBook) = copy(
    isbn = isbn ?: other.isbn,
    series = series ?: other.series,
    startedOn = startedOn ?: other.startedOn,
    finishedOn = finishedOn ?: other.finishedOn,
    finished = finished || other.finished,
    opened = opened || other.opened,
    stars = stars ?: other.stars,
    minutes = minutes ?: other.minutes,
    genres = genres.ifEmpty { other.genres },
    sittings = sittings + other.sittings.filter { new -> sittings.none { it.overlaps(new) } },
    key = key ?: other.key
)

private fun SharedBook.Sitting.overlaps(other: SharedBook.Sitting) =
    heard == other.heard && startedAt < other.endedAt && endedAt > other.startedAt

/** A later file of the same history has most books of the earlier one. */
internal fun List<SharedBook>.isSameHistoryAs(other: List<SharedBook>): Boolean {
    val names = other.map { it.name }.toSet()
    return count { it.name in names } * 2 >= minOf(size, names.size)
}

/** The server takes no more. */
private const val MostGenres = 100
private const val LongestIsbn = 40
