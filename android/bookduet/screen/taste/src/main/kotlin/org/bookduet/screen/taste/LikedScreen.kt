package org.bookduet.screen.taste

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.bookduet.library.history.LikedBooks
import org.bookduet.store.Others
import org.bookduet.store.Past
import org.bookduet.ui.Cover
import org.bookduet.ui.MainButton
import org.bookduet.ui.R as UiR
import org.bookduet.ui.SearchField
import org.bookduet.ui.Side
import org.bookduet.ui.SoftButton
import org.bookduet.ui.SoftText
import org.bookduet.ui.TopBar
import org.bookduet.ui.besideCutoutAndBars
import org.bookduet.ui.drawn

/** What was picked, and what there is to pick from: [found] is null while looking. */
data class LikedShown(
    val text: String = "",
    val picked: List<Past> = emptyList(),
    val found: List<BookToPick>? = null
) {
    fun isPicked(book: BookToPick) = picked.any { it.isThe(book) }
}

private fun Past.isThe(book: BookToPick) = same == book.same || (work != null && work == book.work)

@OptIn(ExperimentalCoroutinesApi::class)
@Inject
class LikedModel(private val liked: LikedBooks, private val picking: PickBook, private val others: Others) :
    ViewModel() {
    val text = MutableStateFlow("")

    private val found = text.flatMapLatest { typed ->
        if (typed.isBlank()) picking.wellKnown() else picking.find(typed).onStart { delay(TypingMillis) }
    }

    val shown: StateFlow<LikedShown> = combine(text, liked.picked, found) { typed, picked, found ->
        LikedShown(typed, picked, found)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(StaysMillis), LikedShown())

    fun tap(book: BookToPick) {
        viewModelScope.launch {
            val picked = shown.value.picked
            val before = picked.find { it.isThe(book) }
            if (before != null) {
                liked.unpick(before)
            } else if (picked.size < LikedBooks.Most) {
                book.other?.let { others.remember(it) }
                liked.pick(book.title, book.author, book.work, book.other?.key)
            }
        }
    }
}

/** What one can do on G10. */
interface LikedActions {
    fun find(text: String)
    fun tap(book: BookToPick)
    fun describe()
    fun done()
    fun back()
}

@Composable
fun LikedScreen(shown: LikedShown, does: LikedActions) {
    // Those picked in an earlier search stay in sight.
    val books = shown.picked.filter { past -> shown.found.orEmpty().none { past.isThe(it) } }
        .map { BookToPick(it.title, it.author, null, it.work) } + shown.found.orEmpty()
    Column(Modifier.fillMaxSize().drawn("G10")) {
        TopBar(stringResource(R.string.liked_title), does::back)
        LazyVerticalGrid(
            GridCells.Adaptive(100.dp),
            Modifier.weight(1f),
            contentPadding = PaddingValues(start = Side, end = Side, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SoftText(stringResource(R.string.liked_about, LikedBooks.Most, shown.picked.size))
                    SearchField(shown.text, stringResource(R.string.liked_find), does::find)
                    if (shown.found?.isEmpty() == true) {
                        SoftText(
                            stringResource(if (shown.text.isBlank()) R.string.liked_offline else R.string.liked_nothing)
                        )
                    }
                }
            }
            items(books, key = { it.same }) { book ->
                val picked = shown.isPicked(book)
                Choice(book, picked, enabled = picked || shown.picked.size < LikedBooks.Most) { does.tap(book) }
            }
        }
        Column(
            Modifier.fillMaxWidth().besideCutoutAndBars().padding(horizontal = Side, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MainButton(stringResource(R.string.liked_done), does::done)
            SoftButton(stringResource(R.string.liked_describe), does::describe)
        }
    }
}

@Composable
private fun Choice(book: BookToPick, picked: Boolean, enabled: Boolean, onTap: () -> Unit) {
    val edge = if (picked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface
    Box(Modifier.toggleable(picked, enabled, Role.Checkbox) { onTap() }) {
        Cover(book.title, book.cover, Modifier.border(3.dp, edge, MaterialTheme.shapes.extraSmall), width = null)
        if (picked) {
            Surface(
                Modifier.align(Alignment.TopEnd).padding(6.dp).size(24.dp),
                CircleShape,
                MaterialTheme.colorScheme.primary
            ) { Icon(painterResource(UiR.drawable.ic_check), null, Modifier.padding(4.dp)) }
        }
    }
}
