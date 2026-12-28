package org.bookduet.screen.library

import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import java.time.LocalDate
import org.bookduet.library.AuthorOnShelf
import org.bookduet.library.Order
import org.bookduet.library.Score
import org.bookduet.library.SeriesOnShelf
import org.bookduet.library.Shown
import org.bookduet.nav.LibraryPart
import org.bookduet.server.KnownBook
import org.bookduet.store.BookList
import org.bookduet.store.Connected
import org.bookduet.store.CountedList
import org.bookduet.store.Other
import org.bookduet.store.Reading
import org.bookduet.testing.checkPictures
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LibraryPicturesTest {
    private val taps = BookTaps({}, {}, {})
    private val wanted = BookList(1, "", wanted = true, madeAt = 0)
    private val travel = BookList(2, "For the train", madeAt = 0)

    @Composable
    private fun Frame(part: LibraryPart, content: @Composable () -> Unit) = LibraryFrame(part, "", {}, {}, {}, content)

    @Test
    fun books() = checkPictures("books") {
        Frame(LibraryPart.Books) { BooksPart(Shown(), paged(someBooks), rememberLazyGridState(), taps, null) {} }
    }

    @Test
    fun askForRatings() = checkPictures("ask_ratings") {
        val ask = AskForRatings(listOf("Open Library", "FantLab"), emptyList()) {}
        Frame(LibraryPart.Books) { BooksPart(Shown(), paged(someBooks), rememberLazyGridState(), taps, ask) {} }
    }

    @Test
    fun askWhereSignedIn() = checkPictures("ask_ratings_signed_in") {
        val ask = AskForRatings(listOf("Open Library", "FantLab", "Hardcover"), listOf("Hardcover")) {}
        Frame(LibraryPart.Books) { BooksPart(Shown(), paged(someBooks), rememberLazyGridState(), taps, ask) {} }
    }

    @Test
    fun series() = checkPictures("series") {
        val amber = SeriesOnShelf("Chronicles of Amber", "Roger Zelazny", someBooks[3].work, read = 1, yours = 2)
        Frame(LibraryPart.Series) { SeriesPart(paged(listOf(amber)), { 10 }, {}) }
    }

    @Test
    fun authors() = checkPictures("authors") {
        val all = listOf(AuthorOnShelf("Виктор Пелевин", 2), AuthorOnShelf("Roger Zelazny", 1))
        Frame(LibraryPart.Authors) { AuthorsPart(listOf(AuthorOnShelf("Roger Zelazny", 1, read = 1)), paged(all), {}) }
    }

    @Test
    fun lists() = checkPictures("lists") {
        val state = ListsState(listOf(CountedList(wanted, 12, 11), CountedList(travel, 5, 0)), notMyTaste = 161)
        Frame(LibraryPart.Lists) { ListsPart(state, "", {}, {}, {}) }
    }

    @Test
    fun selected() = checkPictures("selected") {
        val toSave = ToSave(640_000_000, books = true, audio = true)
        SelectScreen(
            paged(someBooks),
            setOf(1, 3),
            toSave,
            rememberLazyGridState(),
            taps,
            SelectTaps({}, {}, {}, {}, {}, {})
        )
    }

    @Test
    fun sort() = checkPictures("sort") {
        val server = Connected("home", "calibre", "Home server", addedAt = 0)
        SortAndFilter(SortState(Shown(Order.Score, unread = true), 212, listOf(server), rated = 180), {}, {})
    }

    @Test
    fun oneList() = checkPictures("list") {
        val others = listOf(Other(1, "k", "Piranesi", "Susanna Clarke"))
        ListScreen(ListState(travel, others), paged(someBooks), taps, ListTaps({}, {}, {}, {}))
    }

    @Test
    fun addToList() = checkPictures("add_to_list") {
        AddToList(AddToListState(listOf(wanted to true, travel to false)), only = false, { _, _ -> }, {}, {})
    }

    @Test
    fun oneSeries() = checkPictures("one_series") {
        val first = book(
            4,
            "Nine Princes in Amber",
            number = 1.0,
            reading = Reading(4, 1.0, finishedAt = 1_786_000_000_000)
        )
        val second = book(5, "The Guns of Avalon", number = 2.0, score = Score(4.2, 31_000))
        val third = KnownBook("k", "Sign of the Unicorn", "Roger Zelazny", number = 3.0, score = 4.1, ratings = 24_000)
        SeriesScreen(
            SeriesState(
                "Chronicles of Amber",
                "Roger Zelazny",
                partsOf(listOf(first, second), listOf(third), emptyMap()),
                LocalDate.of(2026, 12, 24)
            ),
            PartTaps({}, {}, {}, {})
        )
    }

    @Test
    fun author() = checkPictures("author") {
        val rest = listOf(KnownBook("k", "Lord of Light", "Roger Zelazny", year = 1967, score = 4.1, ratings = 34_000))
        AuthorScreen(
            AuthorState("Roger Zelazny", yours = 2, rest = rest),
            paged(someBooks.takeLast(2)),
            AuthorTaps({}, {}, {}, {}, {}, {})
        )
    }
}
