@file:Suppress("FunctionNaming") // They are sentences.

package org.bookduet.app

import android.content.Context
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import java.io.File
import java.time.Duration
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.bookduet.app.world.FirstStart
import org.bookduet.app.world.Phone
import org.bookduet.app.world.files
import org.bookduet.app.world.work
import org.bookduet.nav.BookRef
import org.bookduet.nav.To
import org.bookduet.store.Connected
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.store.Reading
import org.bookduet.testing.sample
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** What the drawings can't say of books on the phone: what happens over more than one start of the app. */
@RunWith(AndroidJUnit4::class)
class PhoneBooksTest {

    @get:Rule
    val rule = createEmptyComposeRule()

    @After
    fun close() = World.now.close()

    private fun open(what: Walker.() -> Unit) {
        ActivityScenario.launch(MainActivity::class.java).use { Walker(rule, World.now).what() }
    }

    private fun Walker.pick(folder: String) {
        world.phone.folder = world.files.picked(folder)
        tap("A2", "Add a folder")
    }

    private fun Walker.library() = runBlocking { world.database.books().count() }

    @Test
    fun `the start is shown once`() {
        World.now = World().with(listOf(FirstStart))
        open { expect("A1") }
        open {
            expect("A3")
            assertThat(shown()).containsExactly("A3")
        }
    }

    @Test
    fun `books that nobody has opened yet are on Home and lead to their pages`() {
        val alice = FoundBook("a", "Alice", "Lewis Carroll", listOf(FoundFile("epub")))
        val world = World.Part {
            database.connections().put(Connected(Phone.Id, "phone", "This phone", addedAt = 1))
            database.books().add(Phone.Id, listOf(alice), now = 1)
        }
        World.now = World().with(listOf(world))
        open {
            expect("B1")
            assertThat(soon { exists("Just added") }).isTrue()
            tap("B1", "Alice")
            expect("D1")
        }
    }

    @Test
    fun `from a folder to a book with its text and sound and picture and what changes there is seen`() {
        World.now = World().with(listOf(FirstStart))
        World.now.files.put("Books/alice.epub", sample("alice.epub"))
        World.now.files.put("Books/alice.m4b", sample("alice.m4b"))
        open {
            tap("A1", "Books on this phone")
            pick("Books")
            assertThat(soon { exists("2 books found") }).isTrue()
            val shelf = TestShelf(world)
            assertThat(shelf.copiesOf("Alice")).containsExactly("epub", "m4b")
            assertThat(shelf.coverOf("Alice")!!.exists()).isTrue()
        }
        World.now.files.put("Books/kashtanka.fb2", sample("kashtanka.fb2"))
        World.now.files.delete("Books/alice.epub")
        World.now.clock.at = World.now.clock.at.plus(Duration.ofHours(1))
        open {
            val shelf = TestShelf(world)
            assertThat(soon { shelf.copiesOf("Каштанка") == listOf("fb2") }).isTrue()
            assertThat(soon { shelf.copiesOf("Alice") == listOf("m4b") }).isTrue()
        }
    }

    @Test
    fun `a folder that was removed comes back whole`() {
        World.now = World().with(listOf(FirstStart))
        World.now.files.put("Books/alice.epub", sample("alice.epub"))
        open {
            tap("A1", "Books on this phone")
            pick("Books")
            assertThat(soon { library() == 1 }).isTrue()
            tap("A2", "Remove")
            assertThat(soon { library() == 0 }).isTrue()
            expect("C12")
            tap("C12", "Undo")
            assertThat(soon { library() == 1 && exists("1 book found") }).isTrue()
        }
    }

    @Test
    fun `picking nothing changes nothing`() {
        World.now = World().with(listOf(FirstStart))
        open {
            tap("A1", "Books on this phone")
            tap("A2", "Add a folder")
            assertThat(runBlocking { world.database.connections().all().first() }).isEmpty()
        }
    }

    /** Asks the database, because the library's screens are another area. */
    private class TestShelf(private val world: World) {
        fun copiesOf(title: String): List<String> = runBlocking {
            val books = world.database.books()
            books.search(title).flatMap { books.copies(it.id) }.map { it.format }.sorted()
        }

        fun coverOf(title: String) = runBlocking {
            world.database.books().search(title).single().cover?.let { java.io.File(it) }
        }
    }

    @Test
    fun `a comic can be listened to nowhere and every button says why`() {
        val why = "It's made of pictures, with no text to read aloud."
        World.now = World().with(listOf(World.Part {
            val filesDir = ApplicationProvider.getApplicationContext<Context>().filesDir
            val file = File(filesDir, "town.cbz").apply { writeBytes(sample("town.cbz")) }
            val comic = FoundBook("c", "Batman", "DC", listOf(FoundFile("cbz", saved = file.path)), language = "en")
            database.books().add(Phone.Id, listOf(comic), now = 1)
            // Only a book that was opened is on Home with a button.
            database.readings().put(Reading(work("Batman"), fraction = 0.4, openedAt = 2))
        }))
        open {
            val work = now { work("Batman") }
            fun isGrey(code: String, label: String) {
                expect(code)
                assertThat(sees(code, why)).isTrue()
                find(code, Walker.has(label))!!.assertIsNotEnabled()
            }
            open(To.Read(work))
            expect("E1")
            open(To.ReaderMenu(work))
            isGrey("E10", "Listen with")
            open(To.Book(BookRef.Yours(work)))
            isGrey("D1", "Listen")
            open(To.Home)
            isGrey("B1", "Listen")
        }
    }
}
