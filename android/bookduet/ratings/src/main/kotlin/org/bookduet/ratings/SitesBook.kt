package org.bookduet.ratings

import org.bookduet.server.BookName
import org.bookduet.store.bareTitle
import org.bookduet.store.differInNumber
import org.bookduet.store.isSameAuthor
import org.bookduet.store.isSameBook
import org.bookduet.store.searchedAuthor

/** A book as a site has it, under every title and with every way to write its author. */
class SitesBook(val titles: List<String>, val authors: List<String>, val rated: Rated)

/** What to type into a site's search. More words than the name of the book and one author find nothing. */
val BookName.searched: String
    get() = "${bareTitle(title)} ${searchedAuthor(author)}".replace(NoWords, " ").trim()

/** What was found that surely is this book. A site may have it several times: the one most people rated counts. */
fun BookName.among(found: List<SitesBook>): Rated? = found.filter { site ->
    site.titles.any { title -> site.authors.any { isSameBook(this.title, author, title, it) } }
}.maxByOrNull { it.rated.ratings }?.rated

/**
 * The same for what was found by [BookName.isbn]. Files carry wrong numbers, so the author must agree, and the volumes
 * of a set may share one.
 */
fun BookName.numbered(found: List<SitesBook>): Rated? = found.firstOrNull { site ->
    site.authors.any { isSameAuthor(author, it) } && site.titles.any { !differInNumber(title, it) }
}?.rated

/** Signs mean something in some searches, such as a colon. */
private val NoWords = Regex("[^\\p{L}\\p{M}\\p{N}]+")
