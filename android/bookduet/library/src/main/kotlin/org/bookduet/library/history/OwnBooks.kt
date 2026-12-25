package org.bookduet.library.history

import org.bookduet.store.Match
import org.bookduet.store.NamedWork
import org.bookduet.store.Past
import org.bookduet.store.PastBooks
import org.bookduet.store.plainText

/** Finds the books of a history among the reader's own, without asking anyone. */
internal class OwnBooks(private val books: PastBooks) {

    suspend fun match(import: Long) {
        books.matchOwn(import)
        val left = books.unmatched(import)
        val byIsbn = left.mapNotNull { it.isbn }.chunked(AtOnce).flatMap { books.ownByIsbn(it) }
            .associateBy { isbnOf(it.isbn.orEmpty()) }
        val titles = left.flatMap { listOf(plainText(it.title), mainTitle(it.title)) }.distinct()
        val byTitle = titles.chunked(AtOnce).flatMap { books.ownByTitle(it) }.groupBy { plainText(it.title) }
        val found = left.mapNotNull { past ->
            val same = past.isbn?.let(byIsbn::get)
            if (same != null) past.copy(match = Match.Found, work = same.id) else past.among(byTitle)
        }
        books.change(found)
    }

    private fun Past.among(own: Map<String, List<NamedWork>>): Past? {
        val alike = own[plainText(title)].orEmpty()
        val sure = alike.find { shareAName(author, it.author) }
        if (sure != null) return copy(match = Match.Found, work = sure.id)
        // Янн Мартел and Yann Martel can't be compared, but the reader can.
        val perhaps = alike.find { author.isBlank() || inCyrillic(author) != inCyrillic(it.author) }
            ?: own[mainTitle(title)].orEmpty().find { shareAName(author, it.author) }
        return perhaps?.let { copy(match = Match.Unsure, work = it.id) }
    }

    private companion object {
        /** SQLite takes at most 32,766 in one question. */
        const val AtOnce = 10_000
    }
}

private val Subtitle = Regex("[:(\\[]| [-–—] |\\. ")
private val Cyrillic = Regex("\\p{IsCyrillic}")
private const val ShortestName = 3

/** Without what follows: "Dracula: A Mystery Story" is "dracula". */
private fun mainTitle(title: String) = plainText(title.split(Subtitle, limit = 2).first()).ifEmpty { plainText(title) }

/** "Bulgakov" and "Mikhail Bulgakov" do; initials alone don't count. */
private fun shareAName(one: String, other: String): Boolean = namesIn(one).any { it in namesIn(other) }

private fun namesIn(author: String) = plainText(author).split(' ').filter { it.length >= ShortestName }.toSet()

private fun inCyrillic(text: String) = Cyrillic.containsMatchIn(text)
