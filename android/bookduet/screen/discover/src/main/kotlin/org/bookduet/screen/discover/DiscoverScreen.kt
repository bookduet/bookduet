package org.bookduet.screen.discover

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.bookduet.nav.DiscoverPart
import org.bookduet.nav.To
import org.bookduet.ui.SearchDoor
import org.bookduet.ui.SearchField
import org.bookduet.ui.Segments
import org.bookduet.ui.Side
import org.bookduet.ui.drawn
import org.bookduet.ui.listFromTop

private fun DiscoverPart.drawing(hasServer: Boolean) = when (this) {
    DiscoverPart.Mine -> "C1"
    DiscoverPart.All -> if (hasServer) "C2" else "C14"
    DiscoverPart.Free -> "C7"
    DiscoverPart.Shops -> "C8"
}

/** Around every part: how to look for something, and the four parts. Free books are looked for on the spot. */
@Composable
internal fun DiscoverFrame(
    part: DiscoverPart,
    text: String,
    onText: (String) -> Unit,
    go: (To) -> Unit,
    hasServer: Boolean = true,
    content: @Composable () -> Unit
) {
    val inside = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
    Column(Modifier.fillMaxSize().drawn(part.drawing(hasServer)).windowInsetsPadding(inside)) {
        val at = Modifier.padding(start = Side, end = Side, top = 12.dp, bottom = 4.dp)
        when (part) {
            DiscoverPart.Free -> SearchField(text, stringResource(R.string.search_free), onText, at)
            DiscoverPart.Shops -> SearchDoor(stringResource(R.string.search_shops), { go(To.Search()) }, at)
            else -> SearchDoor(stringResource(R.string.search_anything), { go(To.Search()) }, at)
        }
        Segments(DiscoverPart.entries, part, { nameOf(it) }, { go(To.Discover(it)) })
        content()
    }
}

/** What a part shows, one row below the other. */
@Composable
internal fun Rows(content: LazyListScope.() -> Unit) =
    LazyColumn(Modifier.fillMaxSize(), listFromTop(), PaddingValues(bottom = 24.dp), content = content)

@Composable
private fun nameOf(part: DiscoverPart) = stringResource(
    when (part) {
        DiscoverPart.Mine -> R.string.mine
        DiscoverPart.Free -> R.string.for_free
        DiscoverPart.Shops -> R.string.shops
        DiscoverPart.All -> R.string.all
    }
)
