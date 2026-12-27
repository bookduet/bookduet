package org.bookduet.server

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.bookduet.store.DuetDatabase
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.store.Hidden
import org.bookduet.store.Import
import org.bookduet.store.Match
import org.bookduet.store.Past
import org.bookduet.store.Reading
import org.bookduet.store.Setting
import org.bookduet.store.Taste
import org.bookduet.store.TasteKind
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReadersTasteTest {

    private val database = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        DuetDatabase::class.java
    ).build()
    private val books = database.pastBooks()
    private val taste = ReadersTaste(database.tastes(), books, database.settings())

    @After
    fun close() = database.close()

    private suspend fun own(title: String, author: String, language: String? = null): Long {
        val book = FoundBook(title, title, author, listOf(FoundFile("epub")), language = language)
        database.books().add("s", listOf(book), 1)
        return database.books().search(title).first().id
    }

    private suspend fun brought(vararg past: Past, done: Boolean = true) {
        val import = database.imports().start(Import(format = "f", from = "F", at = 1, done = done))
        books.keep(past.map { it.copy(import = import) })
    }

    private suspend fun past() = taste.asked("GB", listOf("en")).taste.past

    @Test
    fun `makes the question of the sample`() = runTest {
        val sample = javaClass.getResource("/suggestions.request.json")!!.readText()
        database.settings().put(Setting(ReadersTaste.Words, "Умная проза с юмором, без ужасов."))
        database.tastes().put(Taste(kind = TasteKind.Author, name = "Зелазны", liked = true))
        database.tastes().put(Taste(kind = TasteKind.Genre, name = "Fantasy", liked = true))
        database.tastes().put(Taste(kind = TasteKind.Genre, name = "Horror", liked = false))
        val pi = own("Жизнь Пи", "Янн Мартел", "ru")
        database.readings().put(Reading(pi, 1.0, finishedAt = 1_797_000_000_000, stars = 5))
        assertThat(taste.asked("GB", listOf("ru", "en"))).isEqualTo(Json.decodeFromString<SuggestionsAsked>(sample))
    }

    @Test
    fun `an author of an anthology isn't sent, as the server takes no such long name`() = runTest {
        val twenty = List(20) { "Author Number $it of Many" }.joinToString()
        listOf(true, false).forEach { liked ->
            database.tastes().put(Taste(kind = TasteKind.Author, name = "$twenty $liked", liked = liked))
            database.tastes().put(Taste(kind = TasteKind.Genre, name = "Genre $liked", liked = liked))
        }
        val sent = taste.asked("GB", listOf("en")).taste
        assertThat(sent.likes.map { it.name }).containsExactly("Genre true")
        assertThat(sent.never.map { it.name }).containsExactly("Genre false")
    }

    @Test
    fun `a book read here and elsewhere is one, and keeps what was said here`() = runTest {
        val emma = own("Emma", "Jane Austen", "en")
        database.readings().put(Reading(emma, 1.0, finishedAt = 5, stars = 2))
        brought(
            Past(import = 0, title = "Emma", author = "Austen, Jane", stars = 5.0, finishedAt = 9, key = "w1"),
            Past(import = 0, title = "Dune", author = "Frank Herbert", opened = true)
        )
        assertThat(past()).containsExactly(
            PastSent(BookName("Emma", "Jane Austen", language = "en", key = "w1"), 2.0, true, 9),
            PastSent(BookName("Dune", "Frank Herbert"))
        ).inOrder()
    }

    @Test
    fun `books of no known day come after those that have one`() = runTest {
        // Rated without being opened here.
        database.readings().put(Reading(own("Emma", "Jane Austen"), stars = 4))
        database.readings().put(Reading(own("Dune", "Frank Herbert"), 1.0, finishedAt = 5, stars = 4))
        brought(
            Past(import = 0, title = "Nemesis", author = "Agatha Christie", finished = true),
            Past(import = 0, title = "Zog", author = "Julia Donaldson", finished = true, finishedAt = 6)
        )
        assertThat(past().map { it.book.title to it.at })
            .containsExactly("Dune" to 5L, "Emma" to null, "Zog" to 6L, "Nemesis" to null).inOrder()
    }

    @Test
    fun `what is kept out or not decided yet shapes nothing`() = runTest {
        val gruffalo = own("The Gruffalo", "Julia Donaldson")
        database.readings().put(Reading(gruffalo, 1.0, finishedAt = 5, notMyTaste = true))
        val zog = own("Zog", "Julia Donaldson")
        database.readings().put(Reading(zog, 1.0, finishedAt = 5))
        brought(
            Past(import = 0, title = "Zog", author = "Julia Donaldson", forChildren = true, counts = false, work = zog),
            Past(import = 0, title = "The Gruffalo", author = "Julia Donaldson", finished = true, work = gruffalo),
            Past(import = 0, title = "Nemesis", author = "Agatha Christie", stars = 3.0, counts = false, key = "w7")
        )
        brought(Past(import = 0, title = "Dune", author = "Frank Herbert", stars = 5.0), done = false)
        database.tastes().hide(Hidden("book", "w9", 1))
        val sent = taste.asked("GB", listOf("en")).taste
        assertThat(sent.past).isEmpty()
        assertThat(sent.hidden).containsExactly("w9", "w7")
    }

    @Test
    fun `ten thousand books become the five hundred that say most`() = runTest {
        brought(
            *Array(10_000) {
                Past(
                    import = 0,
                    title = "$it",
                    author = "A",
                    finishedAt = it.toLong(),
                    stars = if (it < 300) 5.0 else null
                )
            }
        )
        val sent = past()
        assertThat(sent).hasSize(500)
        assertThat(sent.take(300).all { it.stars != null }).isTrue()
        assertThat(sent.last().at).isEqualTo(9_800)
    }

    @Test
    fun `what one history leaves out isn't sent from the reader's own, whichever came first`() = runTest {
        brought(
            Past(import = 0, title = "Zog", author = "Julia Donaldson", finished = true, counts = false),
            Past(import = 0, title = "Emma", author = "Jane Austen", counts = false)
        )
        val zog = own("Zog", "Julia Donaldson")
        val emma = own("Emma", "Jane Austen")
        database.readings().put(Reading(zog, 1.0, finishedAt = 5))
        database.readings().put(Reading(emma, 1.0, finishedAt = 6))
        // Bought and never opened there, but read here.
        assertThat(past().map { it.book.title }).containsExactly("Emma")
        assertThat(books.keptOutCount().first()).isEqualTo(1)
    }

    @Test
    fun `not my taste is not my taste, whatever the histories say`() = runTest {
        val dune = Past(import = 0, title = "Dune", author = "Frank Herbert", finished = true, stars = 5.0)
        brought(dune.copy(counts = false))
        brought(dune)
        val own = own("Dune", "Frank Herbert")
        database.readings().put(Reading(own, 1.0, finishedAt = 5, stars = 4, notMyTaste = true))
        assertThat(past()).isEmpty()
    }

    @Test
    fun `a book we aren't sure of goes by the name its history gives it`() = runTest {
        val wrong = own("Emma's War", "Somebody", "en")
        brought(
            Past(import = 0, title = "Emma", author = "Jane Austen", work = wrong, key = "w1", match = Match.Unsure)
        )
        assertThat(past().single().book).isEqualTo(BookName("Emma", "Jane Austen"))
    }

    @Test
    fun `the question is the same while the reader goes on reading a rated book`() = runTest {
        val emma = own("Emma", "Jane Austen")
        val day = 20_000 * 86_400_000L
        database.readings().put(Reading(emma, 0.2, openedAt = day + 1, stars = 5))
        val before = past()
        database.readings().put(Reading(emma, 0.3, openedAt = day + 60_000, stars = 5))
        assertThat(past()).isEqualTo(before)
    }

    @Test
    fun `a large and odd library makes a small question that the server takes`() = runTest {
        repeat(3_000) { database.tastes().hide(Hidden("book", "h$it", it.toLong())) }
        brought(*Array(3_000) { Past(import = 0, title = "$it", author = "A", key = "k$it", counts = false) })
        val long = "x".repeat(5_000)
        val odd = BookName(long, long, isbn = long, language = long, key = long)
        database.readings().put(Reading(own(long, long, long), 1.0, finishedAt = 5))
        val asked = taste.asked("GB", listOf("en"), List(155_000) { odd })
        assertThat(asked.taste.hidden).hasSize(1_000)
        assertThat(asked.taste.hidden.first()).isEqualTo("h2999")
        assertThat(asked.among).hasSize(1_000)
        val names = asked.among!! + asked.taste.past.map { it.book }
        assertThat(names.distinct()).containsExactly(BookName("x".repeat(500), "x".repeat(500)))
    }
}
