// The tests are named by sentences: without commas and apostrophes, which a phone's code can't have in a name.
@file:Suppress("FunctionNaming")

package org.bookduet.app

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.bookduet.app.world.DrawnServer
import org.bookduet.app.world.DrawnTeacher
import org.bookduet.app.world.HomeServer
import org.junit.Test
import org.junit.runner.RunWith

/** What E18 does to the book, with the player and the server's voice. */
@RunWith(AndroidJUnit4::class)
class SaidWrongTest : Checks() {
    private val listening get() = ApplicationProvider.getApplicationContext<TestDuet>().graph.listening

    private val Walker.server: DrawnServer get() = world.sources[HomeServer.Id] as DrawnServer
    private val Walker.teacher: DrawnTeacher get() = server.teacher
    private fun Walker.canSave() = find("E18", Walker.has("Save") and isEnabled()) != null
    private val stressed = "па\u0301стушеская"

    @Test
    fun `a word is heard in its sentence and then said so`() = walk("E18") {
        assertThat(soon { listening.now.value?.paused == true }).isTrue()
        assertThat(soon { teacher.heard.singleOrNull()?.startsWith("$stressed in Был он обилен") == true }).isTrue()
        tap("E18", "[play]")
        assertThat(soon { teacher.heard.size == 2 }).isTrue()
        server.said.clear()
        tap("E18", "Save")
        expect("E3")
        assertThat(teacher.corrected).containsExactly("пастушеская $stressed in one book")
        assertThat(soon { server.said.any { "пастушеская" in it } }).isTrue()
        assertThat(soon { listening.now.value?.paused == false }).isTrue()
    }

    @Test
    fun `a word can be written as it sounds for all books`() = walk("E18") {
        tap("E18", "Write it as it sounds")
        find("E18", hasSetTextAction())!!.performTextReplacement("пастушецкая")
        tap("E18", "All my books")
        tap("E18", "Save")
        expect("E3")
        assertThat(teacher.corrected).containsExactly("пастушеская пастушецкая everywhere")
    }

    @Test
    fun `nothing is kept while nothing else is chosen`() = walk("E17") {
        tap("E17", "Said wrong")
        see("E18", stressed)
        find("E18", Walker.has("Save"))!!.assertIsNotEnabled()
        tap("E18", stressed)
        assertThat(canSave()).isTrue()
        tap("E18", "пастушеская")
        find("E18", Walker.has("Save"))!!.assertIsNotEnabled()
        assertThat(teacher.corrected).isEmpty()
    }

    @Test
    fun `a server that is away says so and can be asked again`() = walk("E17") {
        server.isAway = true
        tap("E17", "Said wrong")
        see("E18", "Your server doesn't answer now.")
        server.isAway = false
        tap("E18", "Try again")
        see("E18", stressed)
    }
}
