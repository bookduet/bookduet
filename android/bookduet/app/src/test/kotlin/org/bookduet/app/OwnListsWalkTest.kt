package org.bookduet.app

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import com.google.common.truth.Truth.assertThat
import org.bookduet.app.world.DrawnLibrary
import org.bookduet.app.world.ReadLately
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What the drawings say in words only: a list is made, renamed and deleted, and what is typed searches. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-rGB-w393dp-h851dp")
class OwnListsWalkTest {
    @get:Rule(order = 0)
    val nothingWaits = NothingWaits()

    @get:Rule(order = 1)
    val app = createEmptyComposeRule()

    private lateinit var activity: ActivityScenario<MainActivity>
    private lateinit var walker: Walker

    @Before
    fun open() {
        World.now = World().with(listOf(DrawnLibrary, ReadLately))
        activity = ActivityScenario.launch(MainActivity::class.java)
        walker = Walker(app, World.now)
    }

    @After
    fun close() {
        activity.close()
        World.now.close()
    }

    private fun walk(steps: Walker.() -> Unit) {
        walker.tab("Library")
        walker.expect("B2")
        walker.steps()
    }

    @Test
    fun `a list is made with a book on it, renamed, deleted and brought back`() = walk {
        tap("B2", "Белая гвардия")
        tap("D1", "[more menu]")
        tap("D6", "Add to a list")
        tap("B12", "New list")
        app.onNode(hasSetTextAction()).performTextInput("Winter")
        tap("B12", "Done")
        expect("D1")
        tap("D1", "Back")

        tap("B2", "Lists")
        assertThat(sees("B10", "1 book")).isTrue()
        tap("B10", "Winter")
        assertThat(soon { exists("Белая гвардия") }).isTrue()
        tap("B2", "[more menu]")
        app.onNode(Walker.has("Rename")).performClick()
        app.onNode(hasSetTextAction()).performTextReplacement("Snow")
        tap("B2", "Done")
        assertThat(soon { exists("Snow") }).isTrue()

        tap("B2", "[more menu]")
        app.onNode(Walker.has("Delete this list")).performClick()
        expect("B10")
        assertThat(soon { exists("Snow deleted") }).isTrue()
        tap("C12", "Undo")
        assertThat(sees("B10", "Snow")).isTrue()
        assertThat(sees("B10", "1 book")).isTrue()
    }

    @Test
    fun `a search finds a book by a part of its author's name`() = walk {
        app.onNode(hasSetTextAction()).performTextInput("булгак")
        assertThat(soon { exists("Белая гвардия") && !exists("Жизнь Пи") }).isTrue()
    }
}
