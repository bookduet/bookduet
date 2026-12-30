package org.bookduet.screen.discover

import androidx.compose.runtime.Composable
import java.time.LocalDate
import org.bookduet.nav.DiscoverPart
import org.bookduet.server.Suggestions.Kind
import org.bookduet.store.Other
import org.bookduet.suggestions.Board
import org.bookduet.suggestions.FreeAsk
import org.bookduet.suggestions.FreeFound
import org.bookduet.suggestions.RowTaps
import org.bookduet.suggestions.Suggestion
import org.bookduet.suggestions.SuggestionRow
import org.bookduet.testing.checkPictures
import org.bookduet.testing.suggesting.ampir
import org.bookduet.testing.suggesting.anan
import org.bookduet.testing.suggesting.avalon
import org.bookduet.testing.suggesting.courts
import org.bookduet.testing.suggesting.guard
import org.bookduet.testing.suggesting.known
import org.bookduet.testing.suggesting.magician
import org.bookduet.testing.suggesting.owned
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The four parts of Discover, and the sheets over them. */
@RunWith(RobolectricTestRunner::class)
class DiscoverPicturesTest {
    private val today = LocalDate.of(2026, 12, 24)
    private val taps = RowTaps(yours = false, {}, { _, _ -> }, {})
    private val loved = SuggestionRow(
        Kind.LovedInGenres,
        "fantasy and classics",
        listOf(anan.owned(), ampir.owned(2), Suggestion(courts))
    )

    @Test
    fun mine() = checkPictures("mine") {
        val rows = listOf(
            SuggestionRow(
                Kind.BecauseOf,
                "Жизнь Пи",
                listOf(anan.owned(), ampir.owned(2), magician.owned(3), avalon.owned(4))
            ),
            SuggestionRow(Kind.Pick, books = listOf(guard.owned(), avalon.owned(2))),
            SuggestionRow(Kind.Short, books = listOf(magician.owned(), avalon.owned(2)))
        )
        Frame(DiscoverPart.Mine) {
            val liked = mapOf("михаил булгаков" to 2)
            val state = MineState(shown(rows), likedBy = liked, genres = listOf("Fantasy", "Классика"))
            MinePart(state, today, taps, {}, {})
        }
    }

    @Test
    fun nothingYet() = checkPictures("mine_empty") {
        Frame(DiscoverPart.Mine) { MinePart(MineState(shown(emptyList()), hasBooks = false), today, taps, {}, {}) }
    }

    @Test
    fun all() = checkPictures("all") {
        val audio = SuggestionRow(
            Kind.NowAsAudio,
            books = listOf(guard.copy(shops = listOf("A shop", "Home server"), audio = true).owned())
        )
        Frame(DiscoverPart.All) {
            AllPart(shown(listOf(loved, audio)), listOf("Fantasy", "Классика"), emptyList(), today, taps, {}, {})
        }
    }

    @Test
    fun withoutServer() = checkPictures("all_without_server") {
        val board = Board(busy = false, there = false)
        Frame(DiscoverPart.All) { AllPart(board, listOf("Fantasy"), free(false), today, taps, {}, {}) }
    }

    @Test
    fun free() = checkPictures("free") {
        val state = FreeState(
            languages = listOf("ru", "en"),
            libraries = 4,
            loved = FreeFound(free(audio = false), busy = false),
            heard = FreeFound(free(audio = true), busy = false)
        )
        Frame(DiscoverPart.Free) { FreePart(state, today, FreeTaps({}, {}, {}, {})) }
    }

    @Test
    fun freeSearch() = checkPictures("free_search") {
        val found = FreeFound(free(audio = false) + free(audio = true), busy = false, failed = true)
        val state = FreeState(FreeAsk("a"), listOf("ru", "en"), libraries = 4, found = found)
        Frame(DiscoverPart.Free, "a") { FreePart(state, today, FreeTaps({}, {}, {}, {})) }
    }

    @Test
    fun shops() = checkPictures("shops") {
        val new = SuggestionRow(
            Kind.NewByAuthors,
            books = listOf(known("A new novel"), courts, known("Новый роман")).map { Suggestion(it) }
        )
        val listed = InShop(Other(1, "w7", "The Courts of Chaos", "Roger Zelazny"), "Kobo", "£4.99")
        Frame(DiscoverPart.Shops) {
            ShopsPart(ShopsState("GB", new, listOf(listed), shown(emptyList())), today, taps, {})
        }
    }

    @Test
    fun silentServer() = checkPictures("shops_silent") {
        val board = Board(busy = false, there = true, failed = true, since = 1_797_800_000_000)
        Frame(DiscoverPart.Shops) { ShopsPart(ShopsState("GB", null, emptyList(), board), today, taps, {}) }
    }

    @Test
    fun why() = checkPictures("why") { WhySheet(WhyState(anan.owned(), emptyMap()), {}, {}, {}) }

    /** A bestseller: it is in no row that could say why. */
    @Test
    fun optionsOfBook() = checkPictures("book_options") {
        WhySheet(WhyState(Suggestion(known("A new novel")), emptyMap(), inRow = false), null, {}, {})
    }

    @Test
    fun rowOptions() = checkPictures("row_options") { RowSheet(loved, {}, {}, {}) }

    private fun shown(rows: List<SuggestionRow>) = Board(rows, busy = false)

    private fun free(audio: Boolean) = listOf("Alice in Wonderland", "Белые ночи", "Dracula", "Emma").map {
        Suggestion(known(it + if (audio) " aloud" else "", "An author", 4.1, 420_000) { copy(audio = audio) })
    }

    @Composable
    private fun Frame(part: DiscoverPart, text: String = "", content: @Composable () -> Unit) =
        DiscoverFrame(part, text, {}, {}, content = content)
}
