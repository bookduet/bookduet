package org.bookduet.screen.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.bookduet.library.ShelfBook
import org.bookduet.nav.To
import org.bookduet.server.Suggestions
import org.bookduet.store.Mark
import org.bookduet.store.MarkKind
import org.bookduet.store.Work
import org.bookduet.suggestions.SuggestionRow
import org.bookduet.suggestions.toSuggestion
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HomeScreenTest {

    @get:Rule
    val screen = createComposeRule()
    private val went = mutableListOf<To>()
    private val asked = mutableListOf<String>()
    private val taps = HomeTaps(
        onCheck = {},
        onOpen = { asked += "open ${it.book.title}" },
        onWhy = { row, one, yours -> asked += "why ${row?.id} ${one.book.title} $yours" },
        onListen = {},
        onSeen = {},
        go = { went += it }
    )

    private fun books(ids: LongRange) =
        ids.map { ShelfBook(Work(it, "Book $it", "Leo", addedAt = 0), emptyList(), null).toSuggestion() }

    private fun show(vararg pieces: Piece) =
        screen.setContent { HomeScreen(HomeState(pieces.toList()), checking = false, taps) }

    private fun cover(title: String) = screen.onNode(hasContentDescription(title) and hasClickAction())

    private fun SemanticsNodeInteraction.left() = fetchSemanticsNode().positionInRoot.x

    @Test
    fun `when the scores come the best book is still in sight`() {
        var books by mutableStateOf(books(1L..12L))
        screen.setContent {
            HomeScreen(HomeState(listOf(Piece.Row(HomePart.Loved, books))), checking = false, taps)
        }
        val first = cover("Book 1").left()
        books = listOf(books[1]) + books[0] + books.drop(2)
        assertThat(cover("Book 2").left()).isEqualTo(first)
    }

    @Test
    fun `a row leads to a book, to why it is there, and to all of them`() {
        val row = SuggestionRow(Suggestions.Kind.BecauseOf, "Emma", emptyList())
        show(Piece.Row(HomePart.BecauseOf, books(1L..3L), row, To.BestOf(row = row.id, yours = true)))
        cover("Book 1").performClick()
        cover("Book 2").performTouchInput { longClick() }
        screen.onNodeWithText("See all").performClick()
        assertThat(asked).containsExactly("open Book 1", "why BecauseOf Emma Book 2 true").inOrder()
        assertThat(went).containsExactly(To.BestOf(row = row.id, yours = true))
    }

    @Test
    fun `a bestseller can be held, and what is just the reader's own can't`() {
        show(Piece.Row(HomePart.Bestsellers, books(1L..3L)), Piece.Row(HomePart.Added, books(4L..6L)))
        cover("Book 2").performTouchInput { longClick() }
        assertThat(cover("Book 5").fetchSemanticsNode().config.contains(SemanticsActions.OnLongClick)).isFalse()
        assertThat(asked).containsExactly("why null Book 2 true")
    }

    @Test
    fun `the week leads to the numbers and to the goal`() {
        show(Piece.Week(7_800_000, List(7) { it > 2 }, finished = 9, goal = 24, year = 2026))
        screen.onNodeWithText("This week").performClick()
        screen.onNodeWithText("9 of 24 books").performClick()
        assertThat(went).containsExactly(To.Stats(), To.Goals).inOrder()
    }

    @Test
    fun `without a goal the books of the year lead to what they are`() {
        show(Piece.Week(0, List(7) { false }, finished = 1, goal = 0, year = 2026))
        screen.onNodeWithText("1 book").performClick()
        assertThat(went).containsExactly(To.FinishedBooks)
    }

    @Test
    fun `a passage opens the book where it was marked`() {
        val mark = Mark("a", 4, MarkKind.Highlight, at = "here", fraction = 0.1, text = "All happy", madeAt = 1)
        show(Piece.Passage(mark, "Anna Karenina"))
        screen.onNodeWithText("All happy").performClick()
        assertThat(went).containsExactly(To.Read(4, "here"))
    }

    private var chosen by mutableStateOf(listOf(HomePart.Continue, HomePart.Week, HomePart.Pick))

    private fun arrange() = screen.setContent { ArrangeHomeScreen(chosen, { chosen = it }, { asked += "reset" }, {}) }

    @Test
    fun `parts are taken away and added`() {
        arrange()
        screen.onNodeWithContentDescription("Take away This week and goal").performClick()
        assertThat(chosen).containsExactly(HomePart.Continue, HomePart.Pick).inOrder()
        screen.onNodeWithContentDescription("Add This week and goal").performClick()
        assertThat(chosen).containsExactly(HomePart.Continue, HomePart.Pick, HomePart.Week).inOrder()
    }

    @Test
    fun `a part is dragged past two others, and the order counts when it is let go`() {
        arrange()
        val far = 130.dp
        screen.onNodeWithContentDescription("Move Continue").performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(0f, far.toPx() / 10 + 2)) }
        }
        assertThat(chosen.first()).isEqualTo(HomePart.Continue)
        screen.onNodeWithContentDescription("Move Continue").performTouchInput { up() }
        assertThat(chosen).containsExactly(HomePart.Week, HomePart.Pick, HomePart.Continue).inOrder()
        // And once more, from where it is now.
        screen.onNodeWithContentDescription("Move Continue").performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(0f, -far.toPx() / 10 - 2)) }
            up()
        }
        assertThat(chosen.first()).isEqualTo(HomePart.Continue)
    }

    @Test
    fun `who can't drag moves a part with an action`() {
        arrange()
        val actions = screen.onNodeWithContentDescription("Move Picked for you").fetchSemanticsNode()
            .config[SemanticsActions.CustomActions]
        screen.runOnUiThread { actions.first { it.label == "Move up" }.action() }
        screen.waitForIdle()
        assertThat(chosen).containsExactly(HomePart.Continue, HomePart.Pick, HomePart.Week).inOrder()
    }
}
