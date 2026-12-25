package org.bookduet.screen.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.flowOf
import org.bookduet.library.ShelfBook
import org.bookduet.store.Work
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HomeScreenTest {

    @get:Rule
    val screen = createComposeRule()

    private fun left(title: String) =
        screen.onNode(hasContentDescription(title) and hasClickAction()).fetchSemanticsNode().positionInRoot.x

    @Test
    fun `when the scores come the best book is still in sight`() {
        var books by mutableStateOf(
            (1L..12L).map { ShelfBook(Work(it, "Book $it", "Leo", addedAt = 0), emptyList(), null) }
        )
        screen.setContent {
            val saved = remember { flowOf(PagingData.empty<ShelfBook>()) }.collectAsLazyPagingItems()
            HomeScreen(HomeState(unread = books), saved, checking = false, HomeTaps({}, {}, {}, {}, {}, {}))
        }
        val first = left("Book 1")
        books = books.drop(1) + books.first()
        assertThat(left("Book 2")).isEqualTo(first)
    }
}
