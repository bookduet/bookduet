package org.bookduet.screen.home

import androidx.compose.runtime.Composable
import org.bookduet.library.Hearing
import org.bookduet.library.NextPart
import org.bookduet.library.Score
import org.bookduet.library.ShelfBook
import org.bookduet.library.WhySilent
import org.bookduet.nav.To
import org.bookduet.server.Suggestions.Kind
import org.bookduet.store.Copy
import org.bookduet.store.Mark
import org.bookduet.store.MarkKind
import org.bookduet.store.Reading
import org.bookduet.store.Work
import org.bookduet.suggestions.SuggestionRow
import org.bookduet.suggestions.toSuggestion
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
    private val academy = book(7, "The Academy", "Nathan Hystad")
    private val taps = HomeTaps({}, {}, { _, _, _ -> }, {}, {}, {})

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

    private fun row(part: HomePart, vararg books: ShelfBook) =
        Piece.Row(part, books.map { it.toSuggestion() }, all = To.Bestsellers)

    private fun because(of: String, vararg books: ShelfBook) =
        books.map { it.toSuggestion(because = listOf(of)) }.let { all ->
            Piece.Row(HomePart.BecauseOf, all, SuggestionRow(Kind.BecauseOf, of, all), To.Bestsellers)
        }

    private val pick =
        Piece.Pick(listOf(pi, ampir).map { it.toSuggestion(because = listOf("Белая гвардия")) }, emptyMap())

    @Composable
    private fun Home(vararg pieces: Piece, online: Boolean = true, syncs: Boolean = false) =
        HomeScreen(HomeState(pieces.toList(), online, syncs), checking = false, taps)

    @Test
    fun home() = checkPictures("home") {
        Home(
            Piece.GoOn(guard, null, listOf(ampir, corwin)),
            Piece.Week(7_800_000, listOf(true, false, true, true, false, true, true), 9, 24, 2026),
            pick,
            Piece.Series(listOf(NextPart(avalon.part(2.0), corwin.part(1.0).work))),
            because("Белая гвардия", pi, ampir, avalon, academy)
        )
    }

    @Test
    fun firstDay() = checkPictures("first_day") {
        Home(because("Мастер и Маргарита", guard, pi, ampir), row(HomePart.Loved, pi, avalon, academy))
    }

    @Test
    fun moreParts() = checkPictures("more_parts") {
        val said = "Все пройдет. Страдания, муки, кровь, голод и мор."
        Home(
            Piece.Week(0, List(7) { false }, 1, 0, 2026),
            Piece.Passage(
                Mark("a", 1, MarkKind.Highlight, at = "", fraction = 0.9, text = said, madeAt = 1),
                "Белая гвардия"
            ),
            row(HomePart.Wanted, academy, pi)
        )
    }

    @Test
    fun comic() = checkPictures("comic") {
        val batman = book(6, "Бэтмен", "Боб Кейн", null, 0.3, "cbz")
        Home(Piece.GoOn(batman, Hearing.No(WhySilent.Pictures)))
    }

    @Test
    fun offline() = checkPictures("offline") {
        Home(Piece.GoOn(guard, null), row(HomePart.Saved, guard, pi, ampir), online = false, syncs = true)
    }

    @Test
    fun arrange() = checkPictures("arrange") { ArrangeHomeScreen(HomePart.AtFirst, {}, {}, {}) }
}
