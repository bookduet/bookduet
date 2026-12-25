package org.bookduet.screen.book

import java.time.LocalDate
import org.bookduet.library.FreeBook
import org.bookduet.library.Score
import org.bookduet.server.Offer
import org.bookduet.server.Rights
import org.bookduet.server.ScoreDetails
import org.bookduet.store.Connected
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.store.Other
import org.bookduet.testing.checkPictures
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The pages of a book the reader doesn't have. */
@RunWith(RobolectricTestRunner::class)
class ElsewherePicturesTest {
    private val today = LocalDate.of(2026, 12, 24)
    private val score = Score(4.2, 49_000)
    private val courts =
        Other(1, "w7", "The Courts of Chaos", "Roger Zelazny", series = "Chronicles of Amber", seriesNumber = 5.0)
    private val shops = ShopsWith(
        listOf(offer("Kobo", Rights.KeptIfUnprotected, "£4.99"), offer("Amazon", Rights.TheirAppOnly)),
        listOf(offer("Libro.fm", Rights.Kept, "£9.99"), offer("Audible", Rights.TheirAppOnly)),
        busy = false
    )
    private val state = ElsewhereState(courts, "GB", score, shops = shops, listed = true)
    private val taps = ElsewhereTaps({}, {}, {}, {}, {}, {}, {}, {}, {}, {})

    private fun offer(name: String, rights: Rights, price: String? = null) =
        Offer(name, name, "https://example.org/$name", price, rights)

    private fun free(library: String, vararg files: FoundFile, key: String = library) = FreeBook(
        Connected(library, library, library, addedAt = 0),
        FoundBook(key, "Alice in Wonderland", "Lewis Carroll", files.toList(), authorDied = 1898)
    )

    private val alice = ElsewhereState(
        Other(2, "alice", "Alice in Wonderland", "Lewis Carroll", free = true),
        "GB",
        Score(4.1, 420_000),
        free = FreeEditions(
            listOf(
                free("One library", FoundFile("epub", edition = "Best typesetting")),
                free("Another", FoundFile("epub"))
            ),
            List(6) { free("Readers", FoundFile("mp3", minutes = 170), key = "$it") },
            busy = false
        )
    )
    private val freeTaps = FreeTaps({}, {}, {}, {}, {}, {}, {})

    @Test
    fun elsewhere() = checkPictures("elsewhere") { ElsewhereScreen(state, today, taps) }

    @Test
    fun elsewhereWithoutServer() = checkPictures("elsewhere_no_server") {
        ElsewhereScreen(state.copy(score = null, shops = waysInto(courts, "GB")), today, taps)
    }

    @Test
    fun elsewhereSilent() = checkPictures("elsewhere_silent") {
        val old = shops.copy(failed = true, since = 1_797_900_000_000)
        ElsewhereScreen(state.copy(shops = old, free = alice.free), today, taps)
    }

    @Test
    fun freeBook() = checkPictures("free_book") { FreeBookScreen(alice, null, today.year, freeTaps) }

    @Test
    fun freeBookComing() = checkPictures("free_book_coming") {
        FreeBookScreen(alice.copy(country = "US"), Fetching.Busy(0.4), today.year, freeTaps)
    }

    @Test
    fun freeBookFailed() = checkPictures("free_book_failed") {
        FreeBookScreen(alice.copy(free = FreeEditions(busy = false, failed = true)), null, today.year, freeTaps)
    }

    @Test
    fun scores() = checkPictures("scores") {
        val sites = listOf(
            ScoreDetails.OfSource("a", "LiveLib", 4.5, 5, 30_000, 4.4, "https://example.org/a"),
            ScoreDetails.OfSource("b", "FantLab", 8.7, 10, 3_000, 4.4)
        )
        val voices = listOf(
            ScoreDetails.Narration("A. N. Other", 4.6, 2_000, 760),
            ScoreDetails.Narration("Someone Else", 3.1, 90, 665, "Litres"),
            // The same voice, shorter.
            ScoreDetails.Narration("Someone Else", 3.4, 40, 210)
        )
        val details = ScoreDetails("w1", 4.3, 48_100, 4.0, sites, voices)
        ScoresScreen(ScoresState(details, stars = 4, busy = false), ScoresTaps({}, {}, {}, {}, {}))
    }

    @Test
    fun scoresWithoutServer() = checkPictures("scores_no_server") {
        ScoresScreen(ScoresState(there = false, busy = false), ScoresTaps({}, {}, {}, {}, {}))
    }

    @Test
    fun backFromShop() = checkPictures("back_from_shop") {
        val back = BackState("The Courts of Chaos", null, listOf("Kobo", "Libro.fm"))
        BackFromShopScreen(back, "Kobo", bringing = false, BackTaps({}, {}, {}))
    }
}
