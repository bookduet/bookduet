package org.bookduet.screen.reader

import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.bookduet.screen.reader.book.Frame
import org.bookduet.screen.reader.book.OpenBook
import org.bookduet.screen.reader.look.Paper
import org.bookduet.screen.reader.page.PageStyle

/** Android's own line between a phone and something unfolded. */
private val Unfolded = 600.dp

@Composable
fun isUnfolded(): Boolean =
    with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() } >= Unfolded

/** The page of [book]. It is the same one wherever it is shown: it moves here with all that is on it. */
@Composable
internal fun BookPage(book: OpenBook, paper: Paper, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val page by book.view.collectAsStateWithLifecycle(null)
    val scheme = MaterialTheme.colorScheme
    val frame = Frame(
        scheme.surface,
        scheme.primary,
        isUnfolded(),
        PageStyle.NoteLabels(stringResource(R.string.note_go), stringResource(R.string.note))
    )
    SideEffect { book.fit(frame) }
    // Android draws nothing while the phone is locked, and a page that is told to turn then never does.
    LifecycleStartEffect(book, context) {
        book.enter(context)
        onStopOrDispose { book.leave() }
    }
    AndroidView(
        ::FrameLayout,
        modifier,
        onRelease = FrameLayout::removeAllViews,
        update = { place ->
            place.setBackgroundColor(paper.ground.toArgb())
            page?.let { place.hold(it) }
        }
    )
}

private fun FrameLayout.hold(page: View) {
    page.setBackgroundColor(android.graphics.Color.TRANSPARENT)
    if (page.parent === this) return
    (page.parent as? ViewGroup)?.removeView(page)
    removeAllViews()
    addView(page, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
}
