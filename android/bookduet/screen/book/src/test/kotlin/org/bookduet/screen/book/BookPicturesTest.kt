package org.bookduet.screen.book

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import java.time.LocalDate
import org.bookduet.library.Common
import org.bookduet.library.ReadNext
import org.bookduet.library.Score
import org.bookduet.library.ShelfBook
import org.bookduet.library.WhySilent
import org.bookduet.ratings.Rating
import org.bookduet.server.Offer
import org.bookduet.server.Rights
import org.bookduet.store.Connected
import org.bookduet.store.Copy
import org.bookduet.store.Reading
import org.bookduet.store.Saving
import org.bookduet.store.SavingState
import org.bookduet.store.Work
import org.bookduet.testing.checkPictures
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BookPicturesTest {
    private val today = LocalDate.of(2026, 12, 24)
    private val text = Copy(1, 1, "phone", "a", "fb2", pages = 312, saved = "/files/a")
    private val sound = Copy(2, 1, "home", "b", "m4b", 310_000_000, minutes = 760)
    private val guard = ShelfBook(
        Work(1, "Белая гвардия", "Михаил Булгаков", language = "ru", addedAt = 0),
        listOf(text, sound),
        Reading(1, 0.02),
        Score(4.3, 48_000)
    )
    private val state = BookState(
        guard,
        mapOf("home" to "Home server"),
        today = today,
        rating = Rating.Known(Score(4.3, 48_000))
    )
    private val ways = RatingWays({}, {}, {}, today = today)
    private val taps = BookTaps({}, ways, {}, {}, {}, {}, {}, {}, {}, {})

    @Test
    fun book() = checkPictures("book") { BookScreen(state, taps) }

    @Test
    fun unrated() = checkPictures("book_unrated") { BookScreen(state.copy(rating = Rating.None), taps) }

    /** Everything the line under the title can say. */
    @Test
    fun ratingLines() = checkPictures("rating_lines") {
        val home = Connected("home", "bookduet", "Home server", addedAt = 0)
        val score = Score(4.3, 48_000)
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            listOf(
                Rating.Known(score),
                Rating.Known(score, since = 1_797_076_800_000),
                Rating.Looking,
                Rating.None,
                Rating.Silent,
                Rating.SignIn(home),
                Rating.Off
            ).forEach { RatingDoor(it, ways) }
            RatingDoor(Rating.Silent, ways.copy(isOnline = false))
        }
    }

    @Test
    fun scan() = checkPictures("book_scan") {
        val scan = guard.copy(copies = listOf(text.copy(format = "pdf")))
        BookScreen(state.copy(book = scan, silent = WhySilent.Scan), taps)
    }

    @Test
    fun `to read and to hear`() = checkPictures("book_recorded") {
        val toRead = guard.copy(copies = listOf(text))
        BookScreen(state.copy(book = toRead, recorded = Recorded.For("£12.99")), taps)
    }

    @Test
    fun `no voice can read it but there is a recording`() = checkPictures("book_scan_recorded") {
        val scan = guard.copy(copies = listOf(text.copy(format = "pdf")))
        BookScreen(state.copy(book = scan, silent = WhySilent.Scan, recorded = Recorded.Free), taps)
    }

    @Test
    fun finishedAndSaving() = checkPictures("book_finished") {
        val finished = guard.copy(reading = Reading(1, 1.0, finishedAt = 1_786_000_000_000, stars = 4))
        val saving = Saving(2, SavingState.Running, 130_000_000, 310_000_000, 0)
        BookScreen(state.copy(book = finished, saving = mapOf(2L to saving)), taps)
    }

    @Test
    fun menu() = checkPictures("menu") {
        BookMenu(
            state.copy(checkedAt = 0, now = 120_000, fetched = listOf(text)),
            MenuTaps({}, {}, {}, {}, {}, {}, {})
        )
    }

    @Test
    fun about() = checkPictures("about") {
        val alike = listOf("Бег", "Мастер и Маргарита").map { AlikeBook(it, null, 3, null) }
        AboutBookScreen(
            AboutState(
                "Белая гвардия",
                "Михаил Булгаков",
                "Киев, зима 1918 года. Семья Турбиных пытается сохранить дом, пока вокруг рушится прежний мир.",
                listOf("Классика", "Исторический роман"),
                pages = 312,
                year = 1925,
                language = "ru",
                alike = alike
            ),
            AboutTaps({}, {}, {}, {}, {})
        )
    }

    @Test
    fun editions() = checkPictures("editions") {
        val more = Copy(3, 1, "home", "c", "epub", edition = "2016")
        val white = Offer("bol", "bol", "https://example.org/1", rights = Rights.Kept, title = "The White Guard")
        val voice = Offer(
            "shop",
            "A shop",
            "https://example.org/2",
            rights = Rights.Kept,
            narrator = "A. N. Other",
            minutes = 665
        )
        EditionsScreen(
            EditionsState(
                guard.work,
                listOf(text, more, sound),
                state.sources,
                listOf(ToGet(white, audio = false), ToGet(voice, audio = true))
            ),
            {},
            {},
            {}
        )
    }

    @Test
    fun finished() = checkPictures("finished") {
        val next = guard.copy(work = guard.work.copy(id = 2, title = "Собачье сердце"))
        FinishedScreen(
            FinishedState(
                guard.copy(reading = Reading(1, 1.0, stars = 4)),
                12,
                680,
                ReadNext.Close(next, Common.Genre("Классика"))
            ),
            FinishedTaps({ _, _ -> }, {}, {}, {})
        )
    }
}
