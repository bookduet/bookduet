package org.bookduet.screen.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.paging.PagingData
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import kotlinx.coroutines.flow.flowOf
import org.bookduet.library.Score
import org.bookduet.library.ShelfBook
import org.bookduet.store.Copy
import org.bookduet.store.Reading
import org.bookduet.store.Work

@Suppress("LongParameterList") // What the pictures show of a book.
internal fun book(
    id: Long,
    title: String,
    author: String = "Roger Zelazny",
    score: Score? = null,
    number: Double? = null,
    reading: Reading? = null,
    format: String = "epub",
    scoredAt: Long? = null
) = ShelfBook(
    Work(id, title, author, seriesNumber = number, addedAt = 0, scoredAt = scoredAt),
    listOf(Copy(id, id, "home", title, format, saved = "/files/$id".takeIf { id % 2 == 0L })),
    reading,
    score
)

internal val someBooks = listOf(
    book(1, "Белая гвардия", "Михаил Булгаков", Score(4.3, 48_000), reading = Reading(1, 0.42)),
    book(2, "Жизнь Пи", "Янн Мартел", Score(4.0, 1_600_000), format = "m4b"),
    book(3, "Ампир «В»", "Виктор Пелевин", Score(3.9, 12_000)),
    book(4, "Nine Princes in Amber", reading = Reading(4, 1.0, finishedAt = 1), score = Score(4.1, 60_000)),
    book(5, "The Guns of Avalon", scoredAt = 1)
)

@Composable
internal fun <T : Any> paged(items: List<T>): LazyPagingItems<T> =
    remember { flowOf(PagingData.from(items)) }.collectAsLazyPagingItems()
