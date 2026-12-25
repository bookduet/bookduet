package org.bookduet.app

import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.bookduet.app.Walker.Companion.has
import org.bookduet.app.world.DrawnLibrary
import org.bookduet.app.world.FourHundredBooks
import org.bookduet.app.world.ReadLately
import org.bookduet.app.world.TwoLists
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** K2: what an unfolded phone does with its width. The walks over the drawings are all on a narrow one. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-rGB-w832dp-h907dp")
class UnfoldedTest {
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

    private fun walk(steps: Walker.() -> Unit) = walker.steps()

    private fun goBack() = activity.onActivity { it.onBackPressedDispatcher.onBackPressed() }

    private fun leftOf(matcher: SemanticsMatcher) =
        app.onAllNodes(matcher, useUnmergedTree = true).onFirst().fetchSemanticsNode().boundsInRoot.left

    @Test
    fun `a book opens beside the library, and another one takes its place`() = walk {
        tab("Library")
        tap("B2", "Белая гвардия")
        expect("D1")
        assertThat(shown()).containsExactly("B2", "D1")
        assertThat(leftOf(hasTestTag("drawn:D1"))).isGreaterThan(leftOf(hasTestTag("drawn:B2")))
        assertThat(tabIsOpen("Library")).isTrue()

        tap("B2", "Жизнь Пи")
        assertThat(soon { find("D1", hasText("Янн Мартел")) != null }).isTrue()
        tap("D1", "Back")
        assertThat(soon { shown() == setOf("B2") }).isTrue()
    }

    @Test
    fun `what is about a book stays beside the list, and both are there after a sheet`() = walk {
        tab("Library")
        tap("B2", "Белая гвардия")
        tap("D1", "About this book")
        expect("D7")
        assertThat(shown()).containsExactly("B2", "D7")
        tap("D7", "Back")
        tap("D1", "[more menu]")
        expect("D6")
        tap("D6", "Not my taste")
        assertThat(soon { shown().containsAll(setOf("B2", "D1")) }).isTrue()
    }

    @Test
    fun `going back from a book beside a list leaves the list`() {
        runBlocking { with(TwoLists) { World.now.add() } }
        walk {
            tab("Library")
            tap("B2", "Lists")
            tap("B10", "Summer holiday")
            tap("B2", "Жизнь Пи")
            expect("D1")
            goBack()
            assertThat(soon { shown() == setOf("B2") }).isTrue()
            assertThat(exists("Summer holiday")).isTrue()
            goBack()
            expect("B10")
        }
    }

    private fun SemanticsNode.isWhole() = boundsInRoot.height >= size.height

    @Test
    fun `a book that is ticked stays in sight when the actions come beside the books`() {
        runBlocking { with(FourHundredBooks) { World.now.add() } }
        walk {
            tab("Library")
            assertThat(soon { exists("Белая гвардия") }).isTrue()
            find("B2", has("Том 367"))
            val books = app.onAllNodes(hasContentDescription("Том ", substring = true) and hasClickAction())
            val whole = books.fetchSemanticsNodes().withIndex().filter { it.value.isWhole() }
            val lowest = whole.maxBy { it.value.boundsInRoot.bottom }
            books[lowest.index].performTouchInput { longClick() }
            expect("B4")
            val ticked = SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.On)
            assertThat(app.onAllNodes(ticked).fetchSemanticsNodes(false).singleOrNull()?.isWhole()).isTrue()
        }
    }

    @Test
    fun `on Home, what to begin stands beside what to go on with`() = walk {
        assertThat(sees("B1", "Continue")).isTrue()
        assertThat(soon { exists("Unread, close to") }).isTrue()
        assertThat(leftOf(hasText("Unread, close to", substring = true))).isGreaterThan(leftOf(hasText("Continue")))
    }

    @Test
    fun `what the reader opens from the bar fills the screen again`() = walk {
        tab("Library")
        tap("B2", "Белая гвардия")
        expect("D1")
        tab("Library")
        assertThat(soon { shown() == setOf("B2") }).isTrue()
    }
}
