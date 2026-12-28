package org.bookduet.screen.taste

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.time.Clock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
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
import org.bookduet.store.Import
import org.bookduet.store.Past
import org.bookduet.store.Reading
import org.bookduet.store.Taste
import org.bookduet.store.TasteKind
import org.bookduet.suggestions.ReadersWays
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

    private val models = mutableListOf<ViewModel>()

    /** What still runs must not meet a main thread that is being replaced. */
    @After
    fun close() {
        runBlocking { models.forEach { it.viewModelScope.coroutineContext.job.cancelAndJoin() } }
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
        val model = AmazonModel(country, settings, AmazonReminder(context)).also { models += it }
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
        val model = adding("Autobiography")
        model.type("au")
        val first = model.shown.first { Group.Themes in it.groups }.groups
        val names = first.values.flatten().map { it.name }
        assertThat(names).containsExactly("Autobiography", "Jane Austen", "au").inOrder()
        answer.value = Found(emptyList(), listOf(KnownAuthor("Paul Auster", 9)))
        val second = model.shown.first { it.groups[Group.Authors]?.size == 2 }.groups
        assertThat(second.getValue(Group.Authors).map { it.name })
            .containsExactly("Jane Austen", "Paul Auster").inOrder()
    }

    private fun adding(vararg genres: String, liked: Boolean = true) = AddTasteModel(
        liked,
        genres.toList(),
        listOf("Детектив"),
        database.tastes(),
        Choices(
            database.pastBooks(),
            ReadersWays(database.books(), database.nexts(), database.tastes(), country)
        ),
        server,
        country
    ).also { models += it }

    private suspend fun AddTasteModel.names(group: Group) =
        shown.first { it.groups.isNotEmpty() }.groups[group]?.map { it.name }

    @Test
    fun `genres can be chosen without a word, those read most first and each once`() = runTest {
        val book = FoundBook("1", "Emma", "Jane Austen", listOf(FoundFile("epub")), genres = listOf("prose_classic"))
        database.books().add("s", listOf(book), 1)
        val emma = database.books().search("Emma").single().id
        database.readings().put(Reading(emma, fraction = 1.0, finishedAt = 1))
        val model = adding("Classics", "Fantasy")
        assertThat(model.names(Group.ReadMost)).containsExactly("Classics")
        assertThat(model.names(Group.AllGenres)).containsExactly("Fantasy")
        assertThat(model.names(Group.AuthorsReadMost)).containsExactly("Jane Austen")
        // Their history says of whom they read more, though none of those books are here.
        val import = database.imports().start(Import(format = "kindle", from = "Kindle", at = 1, done = true))
        val past = List(2) { Past(import = import, title = "Dune $it", author = "Frank Herbert", finished = true) }
        database.imports().put(past + Past(import = import, title = "Bought", author = "Nobody"))
        val authors = model.shown.map { it.groups[Group.AuthorsReadMost].orEmpty() }.first { it.size == 2 }
        assertThat(authors.map { it.name }).containsExactly("Frank Herbert", "Jane Austen").inOrder()
    }

    @Test
    fun `a tap says so at once, another takes it back, and what is liked isn't refused`() = runTest {
        val tastes = database.tastes()
        suspend fun said() = tastes.all().first().map { it.name to it.liked }
        tastes.put(Taste(kind = TasteKind.Genre, name = "fantasy", liked = false))
        val model = adding("Fantasy", "Horror")
        val (fantasy, horror) = model.shown.first { it.groups.isNotEmpty() }.groups.getValue(Group.AllGenres)
        assertThat(model.shown.value.chosen).isEmpty()
        model.tap(fantasy)
        assertThat(tastes.all().first { it.singleOrNull()?.liked == true }.single().name).isEqualTo("Fantasy")
        assertThat(model.shown.first { it.chosen.isNotEmpty() }.chosen).containsExactly(fantasy.plain)
        model.tap(fantasy)
        tastes.all().first { it.isEmpty() }
        model.likes(false)
        model.shown.first { !it.liked }
        model.tap(horror)
        tastes.all().first { it.isNotEmpty() }
        assertThat(said()).containsExactly("Horror" to false)
    }

    @Test
    fun `what was chosen by another name is there, and stays when it is let go`() = runTest {
        database.tastes().put(Taste(kind = TasteKind.Theme, name = "Bees", liked = true))
        database.tastes().put(Taste(kind = TasteKind.Genre, name = "Детектив", liked = true))
        val model = adding("Fantasy")
        assertThat(model.names(Group.AllGenres)).containsExactly("Fantasy", "Детектив").inOrder()
        assertThat(model.names(Group.Themes)).containsExactly("Bees")
        model.tap(model.shown.value.groups.getValue(Group.Themes).single())
        val after = model.shown.first { it.chosen.size == 1 }
        assertThat(after.groups.getValue(Group.Themes).map { it.name }).containsExactly("Bees")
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
