package org.bookduet.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * Marks what [code] in docs/bookduet/screens draws, so that the end-to-end tests know what they are looking at. One
 * composable may be several drawings: it then says which one it looks like now.
 */
fun Modifier.drawn(code: String): Modifier = testTag("drawn:$code")

/** A page with a way back: a title, content that scrolls, and actions that stay at the bottom. */
@Composable
fun Page(
    code: String,
    title: String,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    bottom: (@Composable ColumnScope.() -> Unit)? = null,
    content: LazyListScope.() -> Unit
) {
    Column(modifier.fillMaxSize().drawn(code)) {
        TopBar(title, onBack, actions)
        Box(Modifier.weight(1f)) {
            LazyColumn(
                Modifier.fillMaxSize(),
                listFromTop(),
                PaddingValues(bottom = 24.dp),
                content = content
            )
        }
        if (bottom != null) {
            Column(
                Modifier.fillMaxWidth().besideCutoutAndBars().padding(horizontal = Side, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = bottom
            )
        }
    }
}

/**
 * For a list whose parts come one after the other. At its start it stays there when a part comes in above; by itself it
 * would stay with what was first until then, and hide the new part.
 */
@Composable
fun listFromTop(): LazyListState {
    val state = rememberLazyListState()
    Snapshot.withoutReadObservation {
        val atTop = state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0
        if (atTop && !state.isScrollInProgress) state.requestScrollToItem(0)
    }
    return state
}

/** What a sheet holds. The app puts it at the bottom, over the screen it was opened from. */
@Composable
fun SheetContent(
    code: String,
    title: String?,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier.fillMaxWidth().drawn(code).padding(bottom = 16.dp)) {
        if (title != null) {
            Text(
                title,
                Modifier.padding(horizontal = Side, vertical = 8.dp).semantics { heading() },
                style = MaterialTheme.typography.titleLarge
            )
        }
        content()
    }
}

/** The space between the content and the sides of the screen. */
val Side = 20.dp
