package org.bookduet.screen.discover

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.bookduet.nav.To
import org.bookduet.ui.BookShape
import org.bookduet.ui.Cover
import org.bookduet.ui.Heading
import org.bookduet.ui.IconAction
import org.bookduet.ui.R as UiR
import org.bookduet.ui.ScoreBadge
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText
import org.bookduet.ui.countText

/**
 * A row of covers under what it is called. Below each is what readers think, and with [standing] whether it is here.
 */
@Composable
internal fun CoverRow(row: SuggestionRow, standing: Boolean, taps: RowTaps) {
    Column {
        RowHeading(row, taps)
        Covers(row.books, taps.onOpen, onWhy = { taps.onWhy(row, it) }) { if (standing) Standing(it) else Rating(it) }
    }
}

/**
 * Stands where a [CoverRow] with [lines] below each cover will be. It is as high, so that what is below stays under a
 * finger.
 */
@Composable
internal fun RowToCome(lines: Int) = Column {
    Spacer(Modifier.height(60.dp))
    CoversToCome(lines)
}

/** The same for [Covers]. */
@Composable
internal fun CoversToCome(lines: Int, square: Boolean = false) = Box(Modifier.fillMaxWidth(), Alignment.Center) {
    val line = with(LocalDensity.current) { MaterialTheme.typography.bodyMedium.lineHeight.toDp() }
    Column(
        Modifier.padding(top = 4.dp, bottom = 8.dp).width(coverWidth()),
        Arrangement.spacedBy(4.dp)
    ) {
        Spacer(Modifier.fillMaxWidth().aspectRatio(if (square) 1f else BookShape))
        repeat(lines) { Spacer(Modifier.height(line)) }
    }
    CircularProgressIndicator()
}

@Composable
internal fun RowHeading(row: SuggestionRow, taps: RowTaps) = Heading(titleOf(row)) {
    IconAction(
        UiR.drawable.ic_dots,
        stringResource(R.string.more_options),
        { taps.go(To.RowOptions(row.id, taps.yours)) }
    )
}

@Composable
internal fun Covers(
    books: List<Suggestion>,
    onOpen: (Suggestion) -> Unit,
    square: Boolean = false,
    onWhy: ((Suggestion) -> Unit)? = null,
    below: @Composable (Suggestion) -> Unit = {}
) {
    val width = coverWidth()
    LazyRow(
        contentPadding = PaddingValues(horizontal = Side, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(books, key = { it.key }) { one ->
            CoverDoor(one, onOpen, Modifier.width(width), square = square, onWhy = onWhy) { below(one) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CoverDoor(
    one: Suggestion,
    onOpen: (Suggestion) -> Unit,
    modifier: Modifier = Modifier,
    square: Boolean = false,
    onWhy: ((Suggestion) -> Unit)? = null,
    below: @Composable () -> Unit = {}
) {
    Column(
        modifier.combinedClickable(
            role = Role.Button,
            onLongClickLabel = onWhy?.let { stringResource(R.string.why) },
            onLongClick = onWhy?.let { { it(one) } }
        ) { onOpen(one) }.padding(bottom = 4.dp),
        Arrangement.spacedBy(4.dp)
    ) {
        Cover(one.book.title, one.cover, width = null, square = square, audio = one.book.audio && square)
        below()
    }
}

@Composable
private fun Standing(one: Suggestion) {
    Rating(one)
    if (one.yours != null) SoftText(stringResource(R.string.yours)) else GetText()
}

/** Looks like a link and is part of what leads to the book. */
@Composable
internal fun GetText() = Text(
    stringResource(R.string.get),
    color = MaterialTheme.colorScheme.primary,
    style = MaterialTheme.typography.labelLarge
)

/** What readers think of [one], when anybody said it. */
@Composable
internal fun Rating(one: Suggestion, modifier: Modifier = Modifier) {
    one.score?.let { ScoreBadge(it, modifier, countText(one.ratings)) }
}

/** Wider when the reader has large text, so that the score stays on its line. */
@Composable
internal fun coverWidth(): Dp = 108.dp * LocalDensity.current.fontScale.coerceIn(1f, MostWider)

private const val MostWider = 1.35f
