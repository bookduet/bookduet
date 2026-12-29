// The tests are named by sentences: without commas and apostrophes, which a phone's code can't have in a name.
@file:Suppress("FunctionNaming", "MagicNumber", "TooManyFunctions")

package org.bookduet.app

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.time.Duration
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.bookduet.app.world.DraculaToHear
import org.bookduet.app.world.DrawnServer
import org.bookduet.app.world.DrawnSpeech
import org.bookduet.app.world.EnglishVoices
import org.bookduet.app.world.HomeServer
import org.bookduet.app.world.askedLibriVox
import org.bookduet.app.world.freeReadings
import org.bookduet.app.world.work
import org.bookduet.library.Voice
import org.bookduet.nav.BookRef
import org.bookduet.nav.To
import org.bookduet.player.Speech
import org.bookduet.sources.Opened
import org.bookduet.sources.Source
import org.bookduet.sources.SourceProblem
import org.bookduet.store.Copy
import org.bookduet.store.FoundBook
import org.bookduet.store.isAudio
import org.junit.Test
import org.junit.runner.RunWith

/** What the drawings of "Listen with" can't show, in the whole app. */
@RunWith(AndroidJUnit4::class)
class ListenWithTest : Checks() {
    private val listening get() = ApplicationProvider.getApplicationContext<TestDuet>().graph.listening

    private fun Walker.book(title: String) = runBlocking { world.work(title) }

    private fun voices(problem: SourceProblem) = World.Part {
        sources[HomeServer.Id] = DrawnServer(this, mapOf("en" to listOf("Arthur")), problem)
    }

    @Test
    fun `a server that cannot read a book says why and the phone reads it`() {
        walk("D17", voices(SourceProblem.Unreachable("home.example", null))) {
            see("D17", "Your server doesn't answer now")
            assertThat(isOn("D17", "This phone's voice")).isTrue()
            tap("D17", "Listen now")
            expect("E3")
            assertThat(soon { listening.now.value?.voice == Voice.Phone }).isTrue()
        }
        walk("D17", voices(SourceProblem.NotFound())) { see("D17", "Your server can't read this book") }
    }

    /** The server of the drawings goes away while its voices and chapters are remembered. */
    private fun Walker.loseServer(why: SourceProblem = SourceProblem.Unreachable("home.example", null)) {
        (world.sources.getValue(HomeServer.Id) as DrawnServer).problem = why
    }

    private fun canListen() = app.onAllNodes(hasText("Listen now") and isEnabled()).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun `a voice that was there is not offered while its server is away`() = walk("D15") {
        tap("D15", "Change")
        expect("D8")
        assertThat(soon { exists("Save") }).isTrue()
        tap("D8", "Back")
        tap("D15", "Back")
        loseServer()
        open(To.Narrators(book("Hyperion")))
        see("D17", "Your server doesn't answer now")
        assertThat(isOn("D17", "This phone's voice")).isTrue()
    }

    @Test
    fun `what is saved of a voice can be heard while its server is away`() = walk("D15") {
        tap("D15", "Change")
        expect("D8")
        tap("D8", "Save")
        assertThat(soon { exists("Saved") }).isTrue()
        tap("D8", "Back")
        tap("D15", "Back")
        loseServer()
        open(To.Narrators(book("Hyperion")))
        see("D17", "Your server doesn't answer now. 1 chapter is on this phone.")
        tap("D17", "Chapters")
        see("D8", "Your server can't be reached")
        assertThat(canListen()).isFalse()
    }

    @Test
    fun `a book that the server cannot read any more says so`() = walk("D15") {
        assertThat(soon { canListen() }).isTrue()
        tap("D15", "Back")
        loseServer(SourceProblem.NotFound())
        open(To.Narrators(book("Hyperion")))
        see("D17", "Your server can't read this book")
    }

    @Test
    fun `a server that never said which voices it has is away and not without voices`() = walk("D17") {
        val server = DrawnServer(world, emptyMap(), SourceProblem.Unreachable("home.example", null))
        world.sources[HomeServer.Id] = server
        tap("D17", "Back")
        open(To.Narrators(book("Белая гвардия")))
        assertThat(soon { exists("Your server doesn't answer now") }).isTrue()
    }

    @Test
    fun `a phone that is slow to list its voices does not hide that there is no server`() = walk(
        "D17",
        World.Part {
            speech = object : Speech by DrawnSpeech {
                override suspend fun voices() = awaitCancellation()
            }
            sources[HomeServer.Id] = object : Source {
                override fun books(): Flow<List<FoundBook>> = emptyFlow()
                override suspend fun open(copy: Copy): Opened = throw SourceProblem.NotFound()
            }
        }
    ) { see("D17", "Needs a server of your own") }

    @Test
    fun `a reading in another language is not of this book`() = walk(
        "D15",
        World.Part { freeReadings("Hyperion", "Dan Simmons", 700, language = "fr") }
    ) {
        assertThat(soon { world.askedLibriVox > 0 }).isTrue()
        assertThat(soon { "D16" in shown() }).isFalse()
        tap("D15", "Back")
        open(To.Book(BookRef.Yours(book("Hyperion"))))
        see("D14", "Audiobook from £12.99, or a voice now")
    }

    @Test
    fun `an old price says how old it is`() = walk("D17") {
        see("D17", "£12.99")
        tap("D17", "Back")
        world.offline = true
        world.clock.at += Duration.ofDays(30)
        open(To.Narrators(book("Hyperion")))
        see("D17", "The prices are from")
        tap("D17", "Back")
        open(To.Book(BookRef.Yours(book("Hyperion"))))
        see("D14", "Audiobook from £12.99 on")
    }

    @Test
    fun `the page knows of a recording when one comes back and the menu asks nobody`() =
        walk("D14", DraculaToHear) {
            open(To.Book(BookRef.Yours(book("Dracula"))))
            see("D14", "Free audiobook, or a voice now")
            val asked = world.askedLibriVox
            tap("D14", "[more menu]")
            expect("D6")
            // The page stops looking when it has been away for five seconds.
            assertWithMessage("The menu asks").that(soon { world.askedLibriVox > asked }).isFalse()
            Thread.sleep(6_000)
            world.offline = true
            tap("D6", "Not my taste")
            expect("D14")
            assertThat(soon { !sees("D14", "Free audiobook") }).isFalse()
        }

    @Test
    fun `the page of a book says that a recording is free`() = walk("D14", EnglishVoices, DraculaToHear) {
        open(To.Book(BookRef.Yours(book("Dracula"))))
        see("D14", "Free audiobook, or a voice now")
    }

    @Test
    fun `a free recording is listened to at once`() = walk("D16") {
        tap("D16", "Get")
        expect("D4")
        see("D4", "15 h 28 min, LibriVox")
        val copy = runBlocking { world.database.books().copies(book("Dracula")).single { it.isAudio }.id }
        tap("D4", "Listen now")
        assertThat(soon { listening.now.value?.voice == Voice.Narrator(copy) }).isTrue()
    }
}
