package org.bookduet.screen.library

import android.icu.text.ListFormatter
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import org.bookduet.library.ShelfBook
import org.bookduet.library.Shown
import org.bookduet.ui.Chips
import org.bookduet.ui.EmptyScreen
import org.bookduet.ui.LinkText
import org.bookduet.ui.Offer
import org.bookduet.ui.R as UiR
import org.bookduet.ui.Side
import org.bookduet.ui.SoftButton
import org.bookduet.ui.drawn

/** The filters used most. The others are in Sort and filter. */
private enum class Quick { All, OnThisPhone, Audiobooks, Unread }

/** The question whether sites may be asked for ratings, and [sites] that would be. [knowing] know who asks. */
class AskForRatings(val sites: List<String>, val knowing: List<String>, val answer: (Boolean) -> Unit)

/** B2, below its frame. B14 as long as [ask] has no answer. */
@Composable
fun BooksPart(
    shown: Shown,
    books: LazyPagingItems<ShelfBook>,
    grid: LazyGridState,
    taps: BookTaps,
    ask: AskForRatings?,
    onShow: ((Shown) -> Shown) -> Unit
) {
    Chips(
        Quick.entries,
        quickOf(shown),
        { nameOf(it) },
        { quick ->
            onShow {
                when (quick) {
                    Quick.All -> Shown(it.order)
                    Quick.OnThisPhone -> it.copy(saved = !it.saved)
                    Quick.Audiobooks -> it.copy(audio = !it.audio)
                    Quick.Unread -> it.copy(unread = !it.unread)
                }
            }
        },
        Modifier.padding(top = 8.dp)
    )
    if (books.itemCount == 0 && books.loadState.refresh is LoadState.NotLoading) {
        Column {
            EmptyScreen(
                UiR.drawable.ic_search,
                stringResource(R.string.nothing_found),
                stringResource(R.string.nothing_found_text),
                Modifier.weight(1f)
            )
            if (shown != Shown(shown.order)) {
                SoftButton(stringResource(R.string.show_all), { onShow { Shown(it.order) } }, Modifier.padding(Side))
            }
        }
    } else {
        // It comes a moment after the books, and would else be above the first of them, out of sight.
        LaunchedEffect(ask == null) {
            if (ask != null && grid.firstVisibleItemIndex <= 1 && !grid.isScrollInProgress) grid.requestScrollToItem(0)
        }
        BookGrid(books, emptySet(), taps, state = grid, before = {
            if (ask != null) wideItem { RatingsOffer(ask) }
        })
    }
}

@Composable
private fun RatingsOffer(ask: AskForRatings) = Offer(
    stringResource(R.string.ask_ratings),
    if (ask.knowing.isEmpty()) {
        stringResource(R.string.ask_ratings_text, together(ask.sites))
    } else {
        stringResource(R.string.ask_ratings_knowing, together(ask.sites), together(ask.knowing))
    },
    Modifier.drawn("B14")
) {
    TextButton({ ask.answer(false) }) { Text(stringResource(R.string.not_now)) }
    LinkText(stringResource(R.string.show_ratings), { ask.answer(true) })
}

private fun together(names: List<String>) = ListFormatter.getInstance().format(names)

private fun quickOf(shown: Shown): Set<Quick> = listOfNotNull(
    Quick.All.takeIf { shown == Shown(shown.order) },
    Quick.OnThisPhone.takeIf { shown.saved },
    Quick.Audiobooks.takeIf { shown.audio },
    Quick.Unread.takeIf { shown.unread }
).toSet()

@Composable
private fun nameOf(quick: Quick) = stringResource(
    when (quick) {
        Quick.All -> R.string.all
        Quick.OnThisPhone -> R.string.on_this_phone
        Quick.Audiobooks -> R.string.audiobooks
        Quick.Unread -> R.string.unread
    }
)
