package org.bookduet.screen.reader

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.bookduet.nav.ContentsPart
import org.bookduet.screen.reader.book.BookNow
import org.bookduet.screen.reader.book.current
import org.bookduet.screen.reader.book.endOf
import org.bookduet.screen.reader.look.Markers
import org.bookduet.store.Mark
import org.bookduet.store.MarkKind
import org.bookduet.ui.Card
import org.bookduet.ui.EmptyScreen
import org.bookduet.ui.Heading
import org.bookduet.ui.IconAction
import org.bookduet.ui.PlainRow
import org.bookduet.ui.R as UiR
import org.bookduet.ui.Side
import org.bookduet.ui.SoftButton
import org.bookduet.ui.SoftText
import org.bookduet.ui.Tabs
import org.bookduet.ui.TopBar
import org.bookduet.ui.besideCutoutAndBars
import org.bookduet.ui.drawn

/** E5, and E15 for the notes and the bookmarks. */
@Composable
internal fun ContentsScreen(now: BookNow, marks: List<Mark>, part: ContentsPart, speed: Double, act: ContentsDo) {
    val (notes, bookmarks) = marks.partition { it.kind == MarkKind.Highlight }
    Column(Modifier.fillMaxSize().drawn(if (part == ContentsPart.Chapters) "E5" else "E15")) {
        TopBar(now.book?.work?.title.orEmpty(), act.back)
        Tabs(ContentsPart.entries, part, { stringResource(nameOf(it)) }, act.open)
        Box(Modifier.weight(1f)) {
            when (part) {
                ContentsPart.Chapters -> Chapters(now, speed, act)
                ContentsPart.Notes -> Marks(notes, bookmarks, act)
                ContentsPart.Bookmarks -> Marks(emptyList(), bookmarks, act)
            }
        }
        if (part != ContentsPart.Chapters && notes.isNotEmpty()) {
            Column(Modifier.besideCutoutAndBars().padding(horizontal = Side, vertical = 12.dp)) {
                SoftButton(stringResource(R.string.share_notes), act.share)
            }
        }
    }
}

private fun nameOf(part: ContentsPart) = when (part) {
    ContentsPart.Chapters -> R.string.contents
    ContentsPart.Notes -> R.string.notes
    ContentsPart.Bookmarks -> R.string.bookmarks
}

@Composable
private fun Chapters(now: BookNow, speed: Double, act: ContentsDo) {
    val here = now.spot?.let(now.chapters::current)
    val list = rememberLazyListState()
    LaunchedEffect(here != null) { here?.let { list.scrollToItem((it - Before).coerceAtLeast(0)) } }
    if (now.stage == BookNow.Stage.Open && now.chapters.isEmpty()) {
        EmptyScreen(
            UiR.drawable.ic_book,
            stringResource(R.string.no_contents),
            stringResource(R.string.no_contents_text)
        )
    }
    LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(bottom = 24.dp)) {
        items(now.chapters.size) { index ->
            val chapter = now.chapters[index]
            val heads = now.chapters.getOrNull(index + 1)?.let { it.depth > chapter.depth } ?: false
            val minutes = now.chapters.endOf(index)?.let { now.length?.minutes(chapter.at ?: it, it, speed) }
            ChapterRow(
                chapter.title,
                chapter.depth,
                heads,
                when {
                    index == here -> stringResource(R.string.you_are_here)
                    heads || minutes == null || minutes == 0 -> null
                    else -> duration(minutes)
                },
                index == here,
                chapter.at?.let { now.length?.page(it) }.takeUnless { heads }
            ) { act.chapter(chapter.href) }
        }
    }
}

/** How many chapters show above the one the reader is in. */
private const val Before = 2

@Composable
private fun ChapterRow(
    title: String,
    depth: Int,
    heads: Boolean,
    text: String?,
    here: Boolean,
    page: Int?,
    onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 52.dp)
            .padding(start = Side + (depth * Indent).dp, end = Side, top = 8.dp, bottom = 8.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically
    ) {
        val colours = MaterialTheme.colorScheme
        // Beside large letters there is no room for more.
        val large = LocalDensity.current.fontScale > LargeText
        Column(Modifier.weight(1f)) {
            Text(
                title,
                color = if (here) colours.primary else colours.onSurface,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold.takeIf { heads || here }
            )
            if (here && text != null) Text(text, color = colours.primary, style = MaterialTheme.typography.bodySmall)
            if (!here && text != null && large) SoftText(text)
        }
        if (!here && text != null && !large) SoftText(text)
        if (page != null) SoftText(page.toString())
    }
}

private const val Indent = 16
private const val LargeText = 1.3f

@Composable
private fun Marks(notes: List<Mark>, bookmarks: List<Mark>, act: ContentsDo) {
    if (notes.isEmpty() && bookmarks.isEmpty()) {
        EmptyScreen(UiR.drawable.ic_bookmark, stringResource(R.string.no_marks), stringResource(R.string.no_marks_text))
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)) {
        items(notes.size, { notes[it].id }) { index -> NoteCard(notes[index], act) }
        bookmarkRows(bookmarks, act)
    }
}

private fun LazyListScope.bookmarkRows(bookmarks: List<Mark>, act: ContentsDo) {
    if (bookmarks.isEmpty()) return
    item { Heading(stringResource(R.string.bookmarks)) }
    items(bookmarks.size, { bookmarks[it].id }) { index ->
        val mark = bookmarks[index]
        val (title, text) = if (mark.inAudio) {
            duration((mark.at.toLongOrNull() ?: 0).div(Minute).toInt()) to
                listOfNotNull(stringResource(R.string.audiobook), mark.chapter).joinToString(", ")
        } else {
            (mark.page?.let { stringResource(R.string.page_number, it) } ?: mark.chapter.orEmpty()) to mark.chapter
        }
        PlainRow(
            title,
            Modifier.clickable(role = Role.Button) { act.mark(mark) },
            text,
            if (mark.inAudio) UiR.drawable.ic_headphones else UiR.drawable.ic_bookmark
        ) {
            IconAction(UiR.drawable.ic_close, stringResource(R.string.remove_named, title), { act.remove(mark) })
        }
    }
}

private const val Minute = 60_000L

@Composable
private fun NoteCard(mark: Mark, act: ContentsDo) {
    val page = mark.page?.let { stringResource(R.string.page_number, it) }
    Card(Modifier.padding(horizontal = Side, vertical = 6.dp)) {
        Row(Modifier.clickable(role = Role.Button) { act.mark(mark) }.height(IntrinsicSize.Min)) {
            Surface(Modifier.width(4.dp).fillMaxHeight(), color = Markers[mark.colour.coerceIn(Markers.indices)]) {}
            Column(Modifier.weight(1f).padding(14.dp), Arrangement.spacedBy(4.dp)) {
                Text(
                    mark.text.orEmpty(),
                    fontStyle = FontStyle.Italic,
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis
                )
                SoftText(listOfNotNull(page, mark.note).joinToString(". "))
            }
            IconAction(
                UiR.drawable.ic_close,
                stringResource(R.string.remove_named, mark.text.orEmpty()),
                { act.remove(mark) }
            )
        }
    }
}
