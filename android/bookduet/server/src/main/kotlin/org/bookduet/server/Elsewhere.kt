package org.bookduet.server

import org.bookduet.store.Other

/** As the phone remembers a book the reader doesn't have. */
fun KnownBook.toOther() = Other(
    key = key,
    title = title,
    author = author,
    series = series,
    seriesNumber = number,
    language = language,
    cover = cover
)

fun Other.toKnown() = KnownBook(key, title, author, series, seriesNumber, language, cover = cover)
