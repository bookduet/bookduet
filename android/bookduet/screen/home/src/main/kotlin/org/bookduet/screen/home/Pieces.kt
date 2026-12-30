package org.bookduet.screen.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import org.bookduet.library.NextPart
import org.bookduet.nav.BookRef
import org.bookduet.nav.To
import org.bookduet.store.Mark
import org.bookduet.suggestions.Covers
import org.bookduet.suggestions.PickOne
import org.bookduet.suggestions.Rating
import org.bookduet.suggestions.Suggestion
import org.bookduet.suggestions.titleOf
import org.bookduet.ui.Card
import org.bookduet.ui.Cover
import org.bookduet.ui.Heading
import org.bookduet.ui.LinkText
import org.bookduet.ui.PlainRow
import org.bookduet.ui.ProgressLine
import org.bookduet.ui.ScoreBadge
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText
import org.bookduet.ui.countText
import org.bookduet.ui.timeText

@Composable
internal fun PieceOnHome(piece: Piece, taps: HomeTaps) = when (piece) {
    is Piece.GoOn -> GoOn(piece, taps)
    is Piece.Week -> Week(piece, taps.go)
    is Piece.Pick -> {
        Heading(stringResource(R.string.home_pick))
        PickOne(piece.books, piece.likedBy, taps.onOpen) { one ->
            val book = one.yours
            if (book != null) if (book.hasText) taps.go(To.Read(book.work.id)) else taps.onListen(book)
        }
    }
    is Piece.Series -> {
        Heading(stringResource(R.string.next_in_series))
        piece.parts.forEach { NextInSeries(it, taps.go) }
    }
    is Piece.Row -> RowOfCovers(piece, taps)
    is Piece.Passage -> Passage(piece, taps.go)
}

/** This week's time and days, and the goal of the year. */
@Composable
private fun Week(week: Piece.Week, go: (To) -> Unit) = Row(
    Modifier.padding(horizontal = Side, vertical = 8.dp).height(IntrinsicSize.Max),
    Arrangement.spacedBy(12.dp)
) {
    Fact(timeText(week.millis), stringResource(R.string.week_read), { go(To.Stats()) }) {
        Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(5.dp)) {
            val colours = MaterialTheme.colorScheme
            week.days.forEach { read ->
                val colour = if (read) colours.primary else colours.outlineVariant
                Box(Modifier.weight(1f).height(5.dp).clip(CircleShape).background(colour))
            }
        }
    }
    if (week.goal > 0) {
        val books = stringResource(R.string.week_of_goal, week.finished, week.goal)
        Fact(books, stringResource(R.string.week_goal, week.year), { go(To.Goals) }) {
            ProgressLine((week.finished.toFloat() / week.goal).coerceAtMost(1f), Modifier.padding(top = 9.dp))
        }
    } else {
        val books = pluralStringResource(R.plurals.week_books, week.finished, week.finished)
        Fact(books, stringResource(R.string.week_finished, week.year), { go(To.FinishedBooks) })
    }
}

@Composable
private fun RowScope.Fact(fact: String, about: String, onClick: () -> Unit, below: @Composable () -> Unit = {}) =
    Card(Modifier.weight(1f).fillMaxHeight()) {
        val said = "$fact $about"
        val door = Modifier.semantics { contentDescription = said }.clickable(role = Role.Button, onClick = onClick)
        Column(door.padding(14.dp)) {
            Text(fact, style = MaterialTheme.typography.titleMedium)
            SoftText(about)
            below()
        }
    }

@Composable
private fun NextInSeries(part: NextPart, go: (To) -> Unit) {
    val work = part.book.work
    PlainRow(
        work.title,
        Modifier.clickable { go(To.Book(BookRef.Yours(work.id))) },
        text = stringResource(
            R.string.part_after,
            work.series.orEmpty(),
            NumberFormat.getInstance().format(work.seriesNumber ?: 0.0),
            part.last.title
        ),
        start = { Cover(work.title, work.cover, width = 64.dp, audio = part.book.hasAudio) },
        below = part.book.score?.let { { ScoreBadge(it.stars, Modifier.padding(top = 4.dp), countText(it.ratings)) } }
    )
}

/** Rows without a reason that a book leaves when it was read or isn't for the reader. */
private val Suggested = setOf(HomePart.Bestsellers, HomePart.Free)

@Composable
private fun RowOfCovers(piece: Piece.Row, taps: HomeTaps) {
    val row = piece.row
    val title = row?.let { titleOf(it) } ?: stringResource(piece.part.title)
    val allOfIt = stringResource(R.string.see_all_of, title)
    Heading(title) {
        piece.all?.let {
            LinkText(
                stringResource(R.string.see_all),
                { taps.go(it) },
                Modifier.semantics { contentDescription = allOfIt }
            )
        }
    }
    Covers(
        piece.books,
        taps.onOpen,
        onWhy = { one: Suggestion -> taps.onWhy(row, one, piece.part != HomePart.Audio) }
            .takeIf { row != null || piece.part in Suggested }
    ) { Rating(it) }
}

/** What the reader once found worth marking. A tap opens the book there. */
@Composable
private fun Passage(piece: Piece.Passage, go: (To) -> Unit) {
    Heading(stringResource(R.string.home_passage))
    Card(Modifier.padding(horizontal = Side, vertical = 4.dp)) {
        Column(
            Modifier.clickable(role = Role.Button) { go(placeOf(piece.mark)) }.padding(16.dp),
            Arrangement.spacedBy(8.dp),
            Alignment.Start
        ) {
            Text(
                piece.mark.text.orEmpty(),
                style = MaterialTheme.typography.bodyLarge,
                fontStyle = FontStyle.Italic,
                overflow = TextOverflow.Ellipsis,
                maxLines = 6
            )
            SoftText(piece.title)
        }
    }
}

private fun placeOf(mark: Mark) =
    To.Read(mark.work, mark.at, copy = mark.copy.takeIf { mark.inAudio }, listen = mark.inAudio)
