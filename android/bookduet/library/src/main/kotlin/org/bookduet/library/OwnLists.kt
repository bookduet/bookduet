package org.bookduet.library

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.time.Clock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.bookduet.store.BookList
import org.bookduet.store.CountedList
import org.bookduet.store.Listed
import org.bookduet.store.Lists
import org.bookduet.store.Other

/** Books to put on a list, or take from it: the reader's own by [works], and [others] they don't have. */
data class Listable(val works: List<Long> = emptyList(), val others: List<Long> = emptyList()) {
    val count: Int get() = works.size + others.size
}

/** The reader's lists. "Want to read" is always there, first; its name is the app's to translate. */
@SingleIn(AppScope::class)
@Inject
class OwnLists(private val lists: Lists, private val clock: Clock) {
    private val one = Mutex()

    val all: Flow<List<CountedList>> = lists.counted().onStart { wanted() }

    /** The list of what the reader wants to read. */
    suspend fun wanted(): Long =
        one.withLock { lists.wanted() ?: lists.make(BookList(name = "", wanted = true, madeAt = clock.millis())) }

    suspend fun make(name: String): Long = lists.make(BookList(name = name.trim(), madeAt = clock.millis()))

    suspend fun rename(list: Long, name: String) = lists.rename(list, name.trim())

    /** What is on it stays in the library. "Want to read" can't be deleted. */
    suspend fun delete(list: Long): Undo {
        val before = lists.all().first().find { it.id == list && !it.wanted } ?: return Undo {}
        val books = lists.on(list).first()
        lists.delete(list)
        return Undo {
            lists.make(before)
            lists.put(books)
        }
    }

    /** A book that is on it already stays as it was. */
    suspend fun add(list: Long, books: Listable) {
        val there = lists.on(list).first()
        val works = books.works - there.mapNotNull { it.work }.toSet()
        val others = books.others - there.mapNotNull { it.other }.toSet()
        lists.put(
            works.map { Listed(list = list, work = it, addedAt = clock.millis()) } +
                others.map { Listed(list = list, other = it, addedAt = clock.millis()) }
        )
    }

    suspend fun take(list: Long, books: Listable) = lists.take(list, books.works, books.others)

    /** Puts [work] on every list that has [other]: the reader got the book they wanted. */
    suspend fun got(other: Long, work: Long) = lists.withOthers(listOf(other)).first().forEach { list ->
        add(list, Listable(listOf(work)))
        take(list, Listable(others = listOf(other)))
    }

    /** The lists that have every one of [books]. */
    fun with(books: Listable): Flow<Set<Long>> =
        combine(lists.withWorks(books.works), lists.withOthers(books.others)) { works, others ->
            when {
                books.others.isEmpty() -> works.toSet()
                books.works.isEmpty() -> others.toSet()
                else -> works intersect others.toSet()
            }
        }

    /** What is on [list] and isn't the reader's. */
    fun othersOn(list: Long): Flow<List<Other>> = lists.othersOn(list)
}
