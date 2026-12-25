package org.bookduet.library.history

import dev.zacsweers.metro.Inject
import java.time.Clock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import org.bookduet.store.Import
import org.bookduet.store.Imports
import org.bookduet.store.Match
import org.bookduet.store.Past
import org.bookduet.store.PastBooks

/** A few books the reader picks by hand when there is no history to bring. They are kept as a small one. */
@Inject
class LikedBooks(private val imports: Imports, private val books: PastBooks, private val clock: Clock) {
    val picked: Flow<List<Past>> = books.liked()

    /** [work] when it is the reader's own, [key] when only our server knows it. */
    suspend fun pick(title: String, author: String, work: Long?, key: String?) {
        val import = imports.all().first().find { it.format == Import.Liked }?.id
            ?: imports.start(Import(format = Import.Liked, from = "", at = clock.millis(), done = true))
        val book = Past(
            import = import,
            title = title,
            author = author,
            finished = true,
            opened = true,
            stars = Best,
            match = Match.Found,
            work = work,
            key = key
        )
        if (picked.first().none { it.same == book.same }) books.keep(listOf(book))
    }

    suspend fun unpick(book: Past) = books.delete(book.id)

    companion object {
        /** Enough to start with, and few enough to do at once. */
        const val Most = 10
        private const val Best = 5.0
    }
}
