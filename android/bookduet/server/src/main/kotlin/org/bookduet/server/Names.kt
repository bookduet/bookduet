package org.bookduet.server

import org.bookduet.store.Work

private const val LongestName = 500
private const val LongestCode = 40

/** The longest name of an author, a genre or a series that the server takes by itself. */
internal const val LongestTaste = 300

fun Work.bookName() = BookName(title, author, isbn, language).short()

/** The server refuses a whole question for one name that is longer than any real one. */
fun BookName.short(): BookName {
    fun String?.code() = this?.takeIf { it.length <= LongestCode }
    return BookName(title.take(LongestName), author.take(LongestName), isbn.code(), language.code(), key.code())
}
