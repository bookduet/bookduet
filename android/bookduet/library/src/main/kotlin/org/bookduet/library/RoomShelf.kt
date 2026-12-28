package org.bookduet.library

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import org.bookduet.store.Books
import org.bookduet.store.Readings
import org.bookduet.store.ShelfQuery
import org.bookduet.store.Work
import org.bookduet.store.WorkOnShelf

/** The [Shelf] in the phone's database. */
@ContributesBinding(AppScope::class)
@SingleIn(AppScope::class)
@Inject
@Suppress("TooManyFunctions") // One for each question of [Shelf].
class RoomShelf(private val books: Books, private val readings: Readings) : Shelf {

    override fun books(shown: Shown): Flow<PagingData<ShelfBook>> =
        Pager(Pages) { books.shelf(queryOf(shown)) }.flow.map { page -> page.map { it.toShelfBook() } }

    override fun count(shown: Shown): Flow<Int> = books.shelfCount(queryOf(shown))

    override suspend fun ids(shown: Shown): List<Long> = books.shelfIds(queryOf(shown))

    override fun series(text: String): Flow<PagingData<SeriesOnShelf>> =
        Pager(Pages) { books.series(ShelfQuery.wordsOf(text)) }.flow.map { page ->
            page.map { SeriesOnShelf(it.series, it.author, books.faceOf(it.series, it.author), it.read, it.yours) }
        }

    override fun authors(text: String): Flow<PagingData<AuthorOnShelf>> =
        Pager(Pages) { books.authors(ShelfQuery.startOf(text)) }.flow.map { page ->
            page.map { AuthorOnShelf(it.author, it.books) }
        }

    override fun authorsRead(text: String): Flow<List<AuthorOnShelf>> =
        books.authorsRead(ShelfQuery.startOf(text), MostRead)
            .map { all -> all.map { AuthorOnShelf(it.author, it.books, it.read) } }.distinctUntilChanged()

    override fun inSeries(name: String, author: String): Flow<List<ShelfBook>> =
        books.inSeries(name, author).map { all -> all.map { it.toShelfBook() } }

    override fun byAuthor(name: String): Flow<List<ShelfBook>> =
        books.ofAuthor(ShelfQuery.startOf(name)).map { all -> all.map { it.toShelfBook() } }

    override fun book(work: Long): Flow<ShelfBook?> =
        combine(books.work(work), books.copiesNow(work), readings.of(work)) { found, copies, reading ->
            found?.let { ShelfBook(it, copies, reading, it.ourScore()) }
        }

    override suspend fun search(text: String, limit: Int): List<ShelfBook> =
        books.search(text, limit).map { ShelfBook(it, books.copies(it.id), readings.of(it.id).first(), it.ourScore()) }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun lastOpened(saved: Boolean): Flow<ShelfBook?> =
        books.lastOpened(saved).distinctUntilChanged().flatMapLatest { it?.let(::book) ?: flowOf(null) }

    private fun queryOf(shown: Shown) = ShelfQuery.of(
        order = if (shown.closest) ShelfQuery.Order.Closest else when (shown.order) {
            Order.Opened -> ShelfQuery.Order.Opened
            Order.Title -> ShelfQuery.Order.Title
            Order.Author -> ShelfQuery.Order.Author
            Order.Score -> ShelfQuery.Order.Score
            Order.Added -> ShelfQuery.Order.Added
            Order.Highest -> ShelfQuery.Order.Highest
        },
        text = shown.text,
        saved = shown.saved,
        audio = shown.audio,
        states = listOfNotNull(
            ShelfQuery.State.Unread.takeIf { shown.unread },
            ShelfQuery.State.Finished.takeIf { shown.finished }
        ),
        notMyTaste = shown.notMyTaste,
        sources = shown.sources,
        list = shown.list,
        author = shown.author,
        genres = shown.genres,
        languages = shown.languages,
        ratings = shown.ratings,
        rated = shown.rated
    )

    private companion object {
        val Pages = PagingConfig(pageSize = 60, enablePlaceholders = true)
        const val MostRead = 20
    }
}

internal fun WorkOnShelf.toShelfBook() = ShelfBook(work, copies, reading, work.ourScore())

private fun Work.ourScore() = score?.let { Score(it, ratings) }
