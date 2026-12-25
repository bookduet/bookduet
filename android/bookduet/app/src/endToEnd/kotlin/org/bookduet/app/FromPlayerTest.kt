// The tests are named by sentences: without commas and apostrophes, which a phone's code can't have in a name.
@file:Suppress("FunctionNaming", "MagicNumber")

package org.bookduet.app

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.bookduet.app.world.Guard
import org.bookduet.app.world.GuardIsHeard
import org.bookduet.app.world.HomeServer
import org.bookduet.app.world.audioFile
import org.bookduet.app.world.work
import org.bookduet.library.Voice
import org.bookduet.nav.To
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.store.Mark
import org.bookduet.store.MarkKind
import org.junit.Test
import org.junit.runner.RunWith

/** From the player to the contents of its book, and on to the page with its voice. */
@RunWith(AndroidJUnit4::class)
class FromPlayerTest : Checks() {
    private val listening get() = ApplicationProvider.getApplicationContext<TestDuet>().graph.listening

    /** The player of a book with a text, without its page under it. */
    private fun Walker.openPlayerOfGuard() {
        open(To.Player(now { work(Guarded) }))
        assertThat(soon { listening.now.value?.run { title == Guarded && !paused && ofMillis != null } == true })
            .isTrue()
        expect("E7")
    }

    @Test
    fun `a chapter chosen in the player is read aloud from its start`() = walk("E7", Guard, GuardIsHeard) {
        openPlayerOfGuard()
        tap("E7", "Chapters")
        tap("E5", "Глава 8")
        expect("E3")
        assertThat(soon { listening.now.value!!.run { atMillis.toDouble() / ofMillis!! } in 0.41..0.43 }).isTrue()
        assertThat(listening.now.value!!.paused).isFalse()
    }

    @Test
    fun `a bookmark in another recording is heard in that recording`() = walk("E7", Guard, GuardIsHeard, AnotherVoice) {
        openPlayerOfGuard()
        val other = now { database.books().copies(work(Guarded)).single { it.narrator == Another }.id }
        assertThat(listening.now.value!!.voice).isNotEqualTo(Voice.Narrator(other))
        tap("E7", "Chapters")
        tap("E5", "Bookmarks")
        tap("E15", "Marked here")
        expect("E3")
        assertThat(soon { listening.now.value!!.voice == Voice.Narrator(other) }).isTrue()
        assertThat(soon { listening.now.value!!.run { atMillis >= 12_000 && !paused } }).isTrue()
    }

    private companion object {
        const val Guarded = "Белая гвардия"
        const val Another = "Второй чтец"

        /** A second recording of Белая гвардия, with a bookmark in it. */
        val AnotherVoice = World.Part {
            val files = listOf(FoundFile("m4a", narrator = Another, minutes = 1))
            database.books().add(HomeServer.Id, listOf(FoundBook("1", Guarded, "Михаил Булгаков", files)), 1)
            val copy = database.books().copies(work(Guarded)).single { it.narrator == Another }.id
            database.books().setSaved(copy, audioFile("short.m4a").path)
            database.marks().put(
                Mark(
                    "mark",
                    work(Guarded),
                    MarkKind.Bookmark,
                    inAudio = true,
                    at = "12000",
                    fraction = 0.4,
                    chapter = "Marked here",
                    madeAt = 1,
                    copy = copy
                )
            )
        }
    }
}
