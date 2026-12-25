package org.bookduet.screen.discover

import org.bookduet.library.Score
import org.bookduet.library.ShelfBook
import org.bookduet.server.KnownBook
import org.bookduet.store.Copy
import org.bookduet.store.Work

internal fun known(
    title: String,
    author: String = "Виктор Пелевин",
    score: Double? = null,
    ratings: Int = 0,
    change: KnownBook.() -> KnownBook = { this }
) = KnownBook("k $title", title, author, score = score, ratings = ratings, language = "ru").change()

/** The same as a book of the reader's own. */
internal fun KnownBook.owned(id: Long = 1, format: String = "epub") = Suggestion(
    this,
    ShelfBook(
        Work(id, title, author, addedAt = 0),
        listOf(Copy(id, id, "phone", key, format)),
        null,
        score?.let { Score(it, ratings) }
    )
)

internal val anan = known("Ананасная вода", score = 4.1, ratings = 31_000) {
    copy(because = listOf("Жизнь Пи"), themes = listOf("magical realism"))
}
internal val ampir = known("Ампир «В»", score = 4.0, ratings = 44_000)
internal val guard = known("Белая гвардия", "Михаил Булгаков", 4.3, 48_000) {
    copy(because = listOf("Михаил Булгаков"))
}
internal val courts = known("The Courts of Chaos", "Roger Zelazny", 4.2, 49_000) { copy(shops = listOf("Kobo")) }
internal val avalon = known("The Guns of Avalon", "Roger Zelazny", 4.3, 62_000)
internal val magician = known("Черный маг", "Михаил Булгаков", 4.3, 210)
