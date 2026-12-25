@file:Suppress("FunctionNaming", "MagicNumber") // They are sentences, about a book of 312 pages.

package org.bookduet.app

import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.time.Duration
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import org.bookduet.app.world.DrawnLibrary
import org.bookduet.app.world.Guard
import org.bookduet.app.world.GuardAloud
import org.bookduet.app.world.SharedServer
import org.bookduet.app.world.clockOf24Hours
import org.bookduet.app.world.marks
import org.bookduet.app.world.work
import org.bookduet.nav.BookRef
import org.bookduet.nav.ContentsPart
import org.bookduet.nav.To
import org.bookduet.store.Mark
import org.bookduet.store.MarkKind
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val Book = "Белая гвардия"

/** The reader's phone and their tablet, with one server. Each is the whole app, with a world of its own. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-rGB-w393dp-h851dp")
class TwoDevicesTest {

    @get:Rule(order = 0)
    val nothingWaits = NothingWaits()

    @get:Rule(order = 1)
    val app = createEmptyComposeRule()

    private val server = SharedServer()
    private val worlds = mutableListOf<World>()

    private fun device(name: String) = World().also {
        World.now = it
        it.me = name
        it.with(listOf(DrawnLibrary, Guard, GuardAloud, World.Part { clockOf24Hours() }, server.connected))
        worlds += it
    }

    @After
    fun close() = worlds.forEach {
        World.now = it
        it.close()
    }

    private fun World.use(what: Walker.() -> Unit) {
        World.now = this
        ActivityScenario.launch(MainActivity::class.java).use { Walker(app, this).what() }
    }

    /** As Android starts it when there is a connection. */
    private fun Walker.connects() {
        world.offline = false
        val done = world.scope.async { ApplicationProvider.getApplicationContext<TestDuet>().syncing.all() }
        assertThat(soon { done.isCompleted }).isTrue()
    }

    private fun Walker.mine() = now {
        database.places().of(work(Book)).first().find { it.device == Place.ThisDevice && it.kind == PlaceKind.Text }
    }!!

    private fun passes(minutes: Long) = worlds.forEach { it.clock.at += Duration.ofMinutes(minutes) }

    @Test
    fun `one reads and the other listens, both offline, and they meet`() {
        val phone = device("Phone")
        val tablet = device("Tablet")
        phone.offline = true
        tablet.offline = true

        phone.use {
            open(To.Contents(now { work(Book) }))
            tap("E5", "Глава 3")
            expect("E1")
            assertThat(soon { mine().page == 38 }).isTrue()
            // The way back is there, though nobody asked for it.
            assertThat(sees("E1", "Back to page 5")).isTrue()
        }
        passes(10)
        tablet.use {
            open(To.Player(now { work(Book) }, atMillis = 9_000_000))
            expect("E7")
            assertThat(soon { mine().fraction > 0.2 }).isTrue()
            tap("E7", "[pause]")
        }
        assertThat(server.places).isEmpty()

        phone.use { connects() }
        tablet.use {
            connects()
            open(To.Devices(now { work(Book) }))
            assertThat(sees("E9", "Phone")).isTrue()
            assertThat(sees("E9", "Page 38, today 21:05")).isTrue()
            assertThat(sees("E9", "2 h 30 min")).isTrue()
        }
        val heard = server.places.single { it.kind == PlaceKind.Audio }
        assertThat(heard.name).isEqualTo("Tablet")

        passes(10)
        phone.use {
            open(To.Read(now { work(Book) }))
            expect("E8")
            assertThat(sees("E8", "You were further on the Tablet")).isTrue()
            assertThat(sees("E8", "today at 21:15. Page 38 here.")).isTrue()
            assertThat(mine().page).isEqualTo(38)
            tap("E8", "Go to page")
            expect("E1")
            // As far into the text as the voice is into the recording.
            assertThat(soon { mine().page == 69 }).isTrue()
            assertThat(sees("E1", "Back to page 38")).isTrue()
            tap("E1", "Back to page 38")
            assertThat(soon { mine().page == 38 }).isTrue()
        }
    }

    /** The menu of the book, on the page about it. */
    private fun Walker.openMenu() {
        open(To.Book(BookRef.Yours(now { work(Book) })))
        tap("D1", "[more menu]")
        expect("D6")
    }

    @Test
    fun `a book finished on one is finished on the other, and opened again too`() {
        val phone = device("Phone")
        val tablet = device("Tablet")
        phone.use {
            openMenu()
            tap("D6", "Mark as finished")
            assertThat(soon { server.finish?.at != null }).isTrue()
        }
        passes(10)
        tablet.use {
            connects()
            openMenu()
            tap("D6", "Mark as not finished")
            assertThat(soon { server.finish?.at == null }).isTrue()
        }
        phone.use {
            connects()
            openMenu()
            assertThat(sees("D6", "Mark as finished")).isTrue()
        }
    }

    @Test
    fun `a note made on one is on the other, and goes with it`() {
        val phone = device("Phone")
        val tablet = device("Tablet")
        tablet.use {
            now {
                val copy = database.books().copies(work(Book)).first { it.format == "epub" }.id
                val note = Mark(
                    "0b8f3f4e-0000-4000-8000-000000000001",
                    work(Book),
                    MarkKind.Highlight,
                    at = "epubcfi(/6/4!/38)",
                    fraction = 0.1,
                    text = "Турбины",
                    note = "Ask grandfather",
                    madeAt = clock.millis(),
                    copy = copy
                )
                database.marks().put(note)
            }
            connects()
        }
        phone.use {
            connects()
            open(To.Contents(now { work(Book) }, ContentsPart.Notes))
            assertThat(sees("E15", "Ask grandfather")).isTrue()
            now {
                val note = marks(Book).single()
                database.marks().put(note.copy(deleted = true, changedAt = clock.millis(), sent = false))
            }
            connects()
        }
        tablet.use {
            connects()
            assertThat(now { marks(Book) }).isEmpty()
        }
    }
}
