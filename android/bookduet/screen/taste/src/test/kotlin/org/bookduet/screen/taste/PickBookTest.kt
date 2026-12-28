package org.bookduet.screen.taste

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.time.Clock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.bookduet.library.Country
import org.bookduet.library.Settings
import org.bookduet.library.history.LikedBooks
import org.bookduet.server.Advice
import org.bookduet.server.BestAsked
import org.bookduet.server.BookList
import org.bookduet.server.Found
import org.bookduet.server.KnownAuthor
import org.bookduet.server.KnownBook
import org.bookduet.server.Told
import org.bookduet.store.DuetDatabase
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.store.TasteKind
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Books, authors and genres to choose from, with a server that is slow to answer or doesn't at all. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-rGB")
class PickBookTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val database = Room.inMemoryDatabaseBuilder(context, DuetDatabase::class.java).build()
    private val settings = Settings(database.settings())
    private val country = Country(settings, context)
    private val answer = MutableStateFlow<Found?>(null)
    private var countryAsked: String? = null

    private val server = object : Advice by AsksNothing {
        override fun search(text: String, country: String, languages: List<String>): Flow<Told<Found>> {
            countryAsked = country
            return answer.filterNotNull().map { Told(it, 1) }
        }
    }

    private val away = object : Advice by AsksNothing {
        override fun search(text: String, country: String, languages: List<String>) = emptyFlow<Told<Found>>()
        override fun best(ask: BestAsked) = emptyFlow<Told<BookList>>()
    }

    @Before
    fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun close() {
        Dispatchers.resetMain()
        database.close()
    }

    private suspend fun own(vararg names: Pair<String, String>) = database.books().add(
        "s",
        names.map { (title, author) -> FoundBook(title, title, author, listOf(FoundFile("epub"))) },
        1
    )

    private fun picking(advice: Advice) = PickBook(database.books(), database.pastBooks(), advice, country)

    @Test
    fun `one's own books don't wait for the server, whose own come after them`() = runTest {
        own("Emma" to "Jane Austen")
        val picking = picking(server)
        assertThat(picking.find("emma").first().map { it.title }).containsExactly("Emma")
        answer.value = Found(listOf(KnownBook("w1", "Emma's War", "Somebody"), KnownBook("w2", "Emma", "Jane Austen")))
        val both = picking.find("emma").first { it.size > 1 }
        assertThat(both.map { it.title }).containsExactly("Emma", "Emma's War").inOrder()
        assertThat(both.first().other?.key).isEqualTo("w2")
    }

    @Test
    fun `one's own book without an author is one with the server's`() = runTest {
        own("Beowulf" to "")
        answer.value = Found(listOf(KnownBook("w1", "Beowulf", "")))
        assertThat(picking(server).find("beowulf").first { it.single().other != null }.single().work).isNotNull()
    }

    @Test
    fun `one's own book is one with the server's, however a shop wrote it`() = runTest {
        own("Wool (Wool Trilogy Series)" to "Hugh Howey")
        answer.value = Found(listOf(KnownBook("w1", "Wool", "Hugh Howey"), KnownBook("w2", "Shift", "Hugh Howey")))
        val found = picking(server).find("wool").first { it.size > 1 }
        assertThat(found.map { it.other?.key }).containsExactly("w1", "w2").inOrder()
        assertThat(found.first().work).isNotNull()
    }

    @Test
    fun `that there is nothing is said only once it is known`() = runTest {
        assertThat(picking(away).find("emma").toList()).containsExactly(emptyList<BookToPick>())
        own("Emma" to "Jane Austen")
        assertThat(picking(away).find("emma").toList().last()).hasSize(1)
        assertThat(picking(away).find(" ").toList()).containsExactly(emptyList<BookToPick>())
    }

    @Test
    fun `the country the reader chose is asked about`() = runTest {
        country.choose("DE")
        answer.value = Found(emptyList())
        val _ = picking(server).find("emma").first()
        assertThat(countryAsked).isEqualTo("DE")
    }

    @Test
    fun `the site of Amazon is the one of the reader's country, or of their choice`() = runTest {
        val model = AmazonModel(country, settings, AmazonReminder(context))
        assertThat(model.amazon.first()).isEqualTo("amazon.co.uk")
        country.choose("DE")
        assertThat(model.amazon.first { it == "amazon.de" }).isEqualTo("amazon.de")
        country.choose("amazon", "FR")
        assertThat(model.amazon.first { it == "amazon.fr" }).isEqualTo("amazon.fr")
        assertThat(model.page).startsWith("https://www.amazon.fr/")
    }

    @Test
    fun `authors and genres on the phone don't wait for the server`() = runTest {
        own("Emma" to "Jane Austen")
        val model = AddTasteModel(
            true,
            listOf("Autobiography"),
            database.tastes(),
            database.pastBooks(),
            server,
            country
        )
        model.type("au")
        val first = model.shown.first { it.found.isNotEmpty() }.found
        assertThat(first.map { it.name }).containsExactly("Autobiography", "Jane Austen", "au").inOrder()
        answer.value = Found(emptyList(), listOf(KnownAuthor("Paul Auster", 9)))
        val second = model.shown.first { it.found.size > first.size }.found
        assertThat(second.filter { it.kind == TasteKind.Author }.map { it.name })
            .containsExactly("Jane Austen", "Paul Auster").inOrder()
    }

    @Test
    fun `a book without an author can be picked and let go`() = runTest {
        own("Poems" to "")
        val liked = LikedBooks(database.imports(), database.pastBooks(), Clock.systemUTC())
        val book = picking(away).find("poems").first().single()
        liked.pick(book.title, book.author, null, null)
        val picked = liked.picked.first()
        assertThat(picked.single().same).isEqualTo(book.same)
        assertThat(LikedShown(picked = picked).isPicked(book)).isTrue()
    }
}
