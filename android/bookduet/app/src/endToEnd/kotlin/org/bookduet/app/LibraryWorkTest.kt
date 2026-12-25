// The tests are named by sentences: without commas and apostrophes, which a phone's code can't have in a name.
@file:Suppress("FunctionNaming", "MagicNumber")

package org.bookduet.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.room.withTransaction
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.bookduet.app.Walker.Companion.has
import org.bookduet.app.world.FourHundredBooks
import org.bookduet.app.world.GuardFetched
import org.bookduet.app.world.HomeServer
import org.bookduet.app.world.TwoLists
import org.bookduet.nav.To
import org.junit.Test
import org.junit.runner.RunWith

/** What the drawings of the library and of a book can't show: a long list, a busy phone, a server that is gone. */
@RunWith(AndroidJUnit4::class)
class LibraryWorkTest : Checks() {

    /** While the phone's database is busy with something else, as when a source adds its books. */
    private fun Walker.whileBusy(what: () -> Unit) {
        val busy = CompletableDeferred<Unit>()
        val over = CompletableDeferred<Unit>()
        val _ = world.scope.launch {
            world.database.withTransaction {
                busy.complete(Unit)
                over.await()
            }
        }
        runBlocking { busy.await() }
        try {
            what()
        } finally {
            over.complete(Unit)
        }
    }

    private fun Walker.press(label: String) = app.onNode(has(label)).performClick()

    @Test
    fun `a file whose server is gone can not be taken from the phone`() = walk(
        "D6",
        GuardFetched,
        World.Part { database.connections().delete(HomeServer.Id) }
    ) {
        assertThat(sees("D6", "Mark as finished")).isTrue()
        assertThat(exists("Remove from this phone")).isFalse()
    }

    @Test
    fun `ticking a book far down leaves it in sight`() = walk("B2", FourHundredBooks) {
        val book = "Том 367"
        assertThat(soon { exists("Белая гвардия") }).isTrue()
        find("B2", has(book))!!.performTouchInput { longClick() }
        expect("B4")
        app.onNode(has(book)).assertIsDisplayed()
        // A tap by its drawing would scroll the books, to look for it there too.
        press("Close")
        expect("B2")
        app.onNode(has(book)).assertIsDisplayed()
    }

    @Test
    fun `books are finished though the reader left the library at once`() = walk("B4") {
        whileBusy {
            tap("B4", "Mark as finished")
            tab("Home")
        }
        assertThat(soon { reading("Черный маг")?.finishedAt != null }).isTrue()
        assertThat(soon { exists("Undo") }).isTrue()
    }

    @Test
    fun `what the menu of a book was asked is done though the reader left at once`() = walk("D6") {
        whileBusy {
            tap("D6", "Not my taste")
            open(To.Home)
            expect("B1")
        }
        assertThat(soon { reading("Белая гвардия")?.notMyTaste == true }).isTrue()
        assertThat(soon { exists("Undo") }).isTrue()
        // What was asked before doesn't lead elsewhere now.
        assertThat(shown()).contains("B1")
    }

    @Test
    fun `a double tap on Done makes one list and stays in the library`() = walk("B10", TwoLists) {
        // The row to tap moves down once the lists are there.
        assertThat(sees("B10", "Summer holiday")).isTrue()
        tap("B10", "New list")
        expect("B12")
        app.onNode(hasSetTextAction() and isFocused()).performTextInput("Winter")
        whileBusy {
            press("Done")
            press("Done")
        }
        assertThat(soon { "B12" !in shown() }).isTrue()
        expect("B10")
        assertThat(sees("B10", "Winter")).isTrue()
        assertThat(runBlocking { world.database.lists().all().first() }.count { it.name == "Winter" }).isEqualTo(1)
    }

    @Test
    fun `sort and filter counts only what the search found`() = walk("B2") {
        app.onNode(hasSetTextAction()).performTextInput("булгак")
        assertThat(soon { !exists("Жизнь Пи") }).isTrue()
        tap("B2", "[sort icon]")
        expect("B7")
        assertThat(sees("B7", "Show 2 books")).isTrue()
        tap("B7", "Show 2 books")
        assertThat(soon { exists("Белая гвардия") && !exists("Жизнь Пи") }).isTrue()
    }
}
