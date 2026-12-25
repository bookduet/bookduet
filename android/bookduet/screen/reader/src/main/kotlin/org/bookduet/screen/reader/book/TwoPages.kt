package org.bookduet.screen.reader.book

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.bookduet.library.Settings
import org.bookduet.screen.reader.look.PageChoices
import org.bookduet.store.Reading
import org.bookduet.store.Readings

/** Where the choice between one and two pages comes from: the reader's last word about it wins. */
data class TwoPages(val now: Boolean?, val book: Boolean?, val all: Boolean) {
    val on: Boolean get() = now ?: book ?: all
    val from: For
        get() = when {
            now != null -> For.Now
            book != null -> For.Book
            else -> For.All
        }

    enum class For { Now, Book, All }
}

/** One or two pages when the phone is unfolded: until the book is closed, else for this book, else for all. */
class TwoPagesChoice(private val work: Long, private val readings: Readings, private val settings: Settings) {
    private val forNow = MutableStateFlow<Boolean?>(null)

    val state: Flow<TwoPages> = combine(
        forNow,
        readings.of(work).map { it?.twoPages }.distinctUntilChanged(),
        settings.of(PageChoices.TwoPages)
    ) { now, book, all -> TwoPages(now, book, all) }

    suspend fun choose(two: Boolean, scope: TwoPages.For) {
        forNow.value = two.takeIf { scope == TwoPages.For.Now }
        if (scope != TwoPages.For.Now) {
            val reading = readings.of(work).first() ?: Reading(work)
            readings.put(reading.copy(twoPages = two.takeIf { scope == TwoPages.For.Book }))
        }
        if (scope == TwoPages.For.All) settings.set(PageChoices.TwoPages, two)
    }
}
