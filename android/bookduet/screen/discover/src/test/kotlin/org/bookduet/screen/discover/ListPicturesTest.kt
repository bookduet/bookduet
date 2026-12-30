package org.bookduet.screen.discover

import androidx.paging.LoadState
import androidx.paging.LoadStates
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import com.google.common.truth.Truth.assertThat
import java.time.LocalDate
import kotlinx.coroutines.flow.flowOf
import org.bookduet.library.ShelfBook
import org.bookduet.server.BestAsked
import org.bookduet.server.InfoSource
import org.bookduet.server.KnownAuthor
import org.bookduet.suggestions.ShopsBest
import org.bookduet.suggestions.ShopsNow
import org.bookduet.suggestions.Suggestion
import org.bookduet.testing.checkPictures
import org.bookduet.testing.suggesting.ampir
import org.bookduet.testing.suggesting.anan
import org.bookduet.testing.suggesting.avalon
import org.bookduet.testing.suggesting.courts
import org.bookduet.testing.suggesting.known
import org.bookduet.testing.suggesting.magician
import org.bookduet.testing.suggesting.owned
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The lists that lead away from Discover, and the search. */
@RunWith(RobolectricTestRunner::class)
class ListPicturesTest {
    private val today = LocalDate.of(2026, 12, 24)
    private val done = LoadState.NotLoading(endOfPaginationReached = true)
    private val taps = SearchTaps({}, {}, {}, {}, {}, {}, {})

    private fun <T : Any> pages(all: List<T>) = flowOf(PagingData.from(all, LoadStates(done, done, done)))

    @Test
    fun best() = checkPictures("best") {
        val books = pages(listOf(avalon.owned(), Suggestion(courts), magician.owned(2)))
        BestScreen(BestState("Fantasy"), books.collectAsLazyPagingItems(), {}, {}, {}, {})
    }

    @Test
    fun freeOnly() = checkPictures("best_free") {
        val books = pages(listOf(Suggestion(known("Dracula", "Bram Stoker")), Suggestion(known("Emma", "Jane Austen"))))
        BestScreen(BestState("Horror", ranked = false), books.collectAsLazyPagingItems(), {}, {}, {}, {})
    }

    @Test
    fun noneFits() = checkPictures("best_none") {
        val books = pages(emptyList<Suggestion>())
        val state = BestState(null, BestAsked.Order.Gems, onlyYours = true)
        BestScreen(state, books.collectAsLazyPagingItems(), {}, {}, {}, {})
    }

    @Test
    fun filter() = checkPictures("filter") {
        val sites = listOf("FantLab", "LiveLib", "Hardcover").map {
            InfoSource(it.lowercase(), it, InfoSource.Kind.Ratings, on = true)
        }
        val filter = BestFilter(languages = listOf("ru", "en"))
        FilterSheet(FilterState(filter, sites, listOf("ru", "en", "nl"), 214), {}, {})
    }

    @Test
    fun bestsellers() = checkPictures("bestsellers") {
        val books = listOf(
            Suggestion(known("Bestseller one", "An author", 4.2, 9_000)),
            Suggestion(courts),
            avalon.owned(),
            Suggestion(known("Bestseller two", "Another author"))
        )
        val lists = listOf("Amazon UK", "Audible UK", "A shop").map {
            ShopsBest(it, it, 1_798_099_200_000, books.withIndex().toList())
        }
        BestsellersScreen(BestsellersState(ShopsNow(lists, busy = false)), today, {}, {}, {}, {}, {}, {}, {})
    }

    @Test
    fun `bestsellers start with those many people love, and those nobody rated are apart`() {
        val sold = listOf(null to 0, 3.9 to 13, 4.3 to 200, 4.3 to 9_000).mapIndexed { index, (score, ratings) ->
            Suggestion(known("Book ${index + 1}", score = score, ratings = ratings))
        }
        val lists = listOf(ShopsBest("a", "A shop", null, sold.withIndex().toList()))
        val loved = BestsellersState(ShopsNow(lists)).shown!!
        assertThat(loved.books.map { it.index }).containsExactly(0, 1, 2).inOrder()
        assertThat(loved.books.map { it.value.book.title }).containsExactly("Book 4", "Book 3", "Book 2").inOrder()
        assertThat(loved.unrated.map { it.book.title }).containsExactly("Book 1")
        assertThat(BestsellersState(ShopsNow(lists), order = BestsellerOrder.Sold).shown).isEqualTo(lists.single())
    }

    @Test
    fun authors() = checkPictures("authors") {
        val authors = listOf(
            AuthorAtHand(KnownAuthor("Михаил Булгаков", 12, 4.5), 4),
            AuthorAtHand(KnownAuthor("Terry Pratchett", 41, 4.4), 41)
        )
        BestAuthorsScreen(
            AuthorsState(listOf("Fantasy", "Классика"), authors = authors, busy = false),
            today,
            {},
            {},
            {},
            {}
        )
    }

    @Test
    fun search() = checkPictures("search") {
        val yours = pages(listOf(ampir.owned().yours!!, anan.owned(2).yours!!))
        val state = SearchState(
            "пелевин",
            other = listOf(
                Suggestion(
                    known("Омон Ра") { copy(shops = listOf("A shop"), audio = true, score = 4.2, ratings = 52_000) }
                ),
                Suggestion(known("Generation «П»") { copy(shops = listOf("A shop", "Another shop")) })
            ),
            authors = listOf(AuthorAtHand(KnownAuthor("Виктор Пелевин", 42), 2)),
            yours = 2,
            busy = false
        )
        SearchScreen("пелевин", state, yours.collectAsLazyPagingItems(), emptyList(), emptyList(), taps)
    }

    @Test
    fun nothingFound() = checkPictures("search_nothing") {
        val state =
            SearchState("пилевен", meant = listOf(KnownAuthor("Виктор Пелевин", 42)), yours = 0, busy = false)
        val none = pages(emptyList<ShelfBook>())
        SearchScreen("пилевен", state, none.collectAsLazyPagingItems(), emptyList(), emptyList(), taps)
    }

    @Test
    fun beforeTyping() = checkPictures("search_start") {
        val none = pages(emptyList<ShelfBook>())
        val wishes = listOf(Wish("пилевен", 0), Wish("Омон Ра", 0, found = true))
        SearchScreen("", SearchState(busy = false), none.collectAsLazyPagingItems(), listOf("Fantasy"), wishes, taps)
    }
}
