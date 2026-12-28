package org.bookduet.screen.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import kotlinx.coroutines.flow.flowOf
import org.bookduet.library.CloseBook
import org.bookduet.library.CloseBooks
import org.bookduet.library.Common
import org.bookduet.library.Hearing
import org.bookduet.library.NextPart
import org.bookduet.library.Score
import org.bookduet.library.ShelfBook
import org.bookduet.library.WhySilent
import org.bookduet.store.Copy
import org.bookduet.store.Reading
import org.bookduet.store.Work
import org.bookduet.testing.checkPictures
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HomePicturesTest {
    private val guard = book(1, "Белая гвардия", "Михаил Булгаков", Score(4.3, 48_000), 0.02, "epub", "m4b")
    private val pi = book(2, "Жизнь Пи", "Янн Мартел", Score(4.0, 1_600_000))
    private val ampir = book(3, "Ампир «В»", "Виктор Пелевин", Score(3.9, 12_000))
    private val corwin = book(4, "Nine Princes in Amber", "Roger Zelazny")
    private val avalon = book(5, "The Guns of Avalon", "Roger Zelazny", Score(4.2, 31_000))
    private val taps = HomeTaps({}, {}, {}, {}, {}, {})

    @Suppress("LongParameterList") // What the pictures show of a book.
    private val unrated = book(7, "The Academy", "Nathan Hystad").let { it.copy(work = it.work.copy(scoredAt = 1)) }

    @Suppress("LongParameterList") // What a test may say of a book.
    private fun book(
        id: Long,
        title: String,
        author: String,
        score: Score? = null,
        read: Double = 0.0,
        vararg formats: String = arrayOf("epub")
    ) = ShelfBook(
        Work(id, title, author, addedAt = 0),
        formats.mapIndexed { index, format -> Copy(id * 10 + index, id, "home", title, format) },
        Reading(id, read),
        score
    )

    private fun ShelfBook.part(number: Double) =
        copy(work = work.copy(series = "Chronicles of Amber", seriesNumber = number))

    @Composable
    private fun Home(state: HomeState, saved: List<ShelfBook> = emptyList()) = HomeScreen(
        state,
        remember { flowOf(PagingData.from(saved)) }.collectAsLazyPagingItems(),
        checking = false,
        taps
    )

    @Test
    fun home() = checkPictures("home") {
        val close = listOf(pi, ampir, avalon).map { CloseBook(it, Common.Genre("Классика")) }
        Home(
            HomeState(
                last = guard,
                nextParts = listOf(NextPart(avalon.part(2.0), corwin.part(1.0).work)),
                close = CloseBooks(guard.work, close),
                syncs = true
            )
        )
    }

    @Test
    fun comic() = checkPictures("comic") {
        val batman = book(6, "Бэтмен", "Боб Кейн", null, 0.3, "cbz")
        Home(HomeState(last = batman, hearing = Hearing.No(WhySilent.Pictures)))
    }

    @Test
    fun firstBooks() = checkPictures("first_books") { Home(HomeState(unread = listOf(pi, unrated, ampir, avalon))) }

    @Test
    fun offline() = checkPictures("offline") { Home(HomeState(online = false, last = guard), listOf(guard, pi, ampir)) }
}
