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
                    stars = 5.0.takeIf { _ ->
                        it <
                            300
                    }
                )
            }
        )
        val sent = past()
        assertThat(sent).hasSize(500)
        assertThat(sent.take(300).all { it.stars != null }).isTrue()
        assertThat(sent.last().at).isEqualTo(9_800)
    }
}
