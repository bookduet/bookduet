package org.bookduet.screen.taste

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import java.text.NumberFormat
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import org.bookduet.library.history.Columns
import org.bookduet.library.history.Histories
import org.bookduet.library.history.TableLook
import org.bookduet.library.history.dayOf
import org.bookduet.library.history.starsOf
import org.bookduet.nav.To
import org.bookduet.ui.Card
import org.bookduet.ui.ChoiceSheet
import org.bookduet.ui.Heading
import org.bookduet.ui.MainButton
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText
import org.bookduet.ui.ValueRow

data class ColumnsShown(val file: String, val look: TableLook, val columns: Columns)

@AssistedInject
class ColumnsModel(@Assisted private val import: Long, private val histories: Histories, app: CoroutineScope) :
    Working(app) {
    /** Null while the file is looked at. */
    val shown = MutableStateFlow<ColumnsShown?>(null)

    init {
        start({ histories.table(import) }) { found ->
            shown.value = found?.let { (file, look) -> ColumnsShown(file, look, look.guess) }
        }
    }

    fun use(columns: Columns) {
        shown.value = shown.value?.copy(columns = columns)
    }

    fun bring(go: (To) -> Unit) {
        val columns = shown.value?.columns ?: return
        start({ histories.readTable(import, columns) }) { go(To.WhatCounts(it)) }
    }

    @AssistedFactory
    fun interface Factory {
        fun of(import: Long): ColumnsModel
    }
}

/** What a column can be used for, each with the ways to say so: a rating column can be out of 5 or out of 10. */
private enum class Use(val title: Int) {
    Title(R.string.columns_book),
    Author(R.string.columns_author),
    Stars(R.string.columns_stars),
    Finished(R.string.columns_finished),
    Isbn(R.string.columns_isbn);

    fun of(columns: Columns): Columns = when (this) {
        Title -> Columns(columns.title)
        Author -> Columns(null, author = columns.author)
        Stars -> Columns(null, stars = columns.stars, outOf = columns.outOf.takeIf { columns.stars != null } ?: Best)
        Finished -> Columns(null, finished = columns.finished, dayFirst = columns.dayFirst || columns.finished == null)
        Isbn -> Columns(null, isbn = columns.isbn)
    }

    fun put(choice: Columns, into: Columns): Columns = when (this) {
        Title -> into.copy(title = choice.title)
        Author -> into.copy(author = choice.author)
        Stars -> into.copy(stars = choice.stars, outOf = choice.outOf)
        Finished -> into.copy(finished = choice.finished, dayFirst = choice.dayFirst)
        Isbn -> into.copy(isbn = choice.isbn)
    }

    fun choices(look: TableLook, now: Columns): List<Columns> {
        val each = look.columns.indices.flatMap { column ->
            when (this) {
                Title -> listOf(Columns(column))
                Author -> listOf(Columns(null, author = column))
                Stars -> look.scales[column].orEmpty().map { Columns(null, stars = column, outOf = it) }
                Finished ->
                    if (column in look.eitherOrder) {
                        listOf(true, false).map { Columns(null, finished = column, dayFirst = it) }
                    } else {
                        // The guess knows the order when the column itself tells it.
                        val dayFirst = column != look.guess.finished || look.guess.dayFirst
                        listOf(Columns(null, finished = column, dayFirst = dayFirst))
                    }
                Isbn -> listOf(Columns(null, isbn = column))
            }
        }
        // Without a title there is no book, so it can't be left out.
        val none = listOf(Columns(null)).filter { this != Title || of(now) == it }
        return none + each
    }
}

private const val Best = 5

@Composable
fun ColumnsScreen(shown: ColumnsShown, work: Work, onUse: (Columns) -> Unit, onRight: () -> Unit, onBack: () -> Unit) {
    var choosing by remember { mutableStateOf<Use?>(null) }
    val (file, look, columns) = shown
    Page(
        "G9",
        stringResource(R.string.columns_title),
        onBack,
        bottom = {
            WorkNote(work)
            MainButton(
                stringResource(R.string.columns_right),
                onRight,
                enabled = columns.title != null && !work.busy
            )
        }
    ) {
        item { Note(pluralStringResource(R.plurals.columns_rows, look.rows, file, look.rows)) }
        item {
            Use.entries.forEach { use ->
                ValueRow(stringResource(use.title), nameOf(use.of(columns), look), { choosing = use })
            }
        }
        item {
            Heading(stringResource(R.string.columns_first))
            FirstRow(look, columns)
        }
    }
    choosing?.let { use ->
        ChoiceSheet(
            stringResource(use.title),
            use.choices(look, columns),
            use.of(columns),
            { nameOf(it, look) },
            { onUse(use.put(it, columns)) }
        ) { choosing = null }
    }
}

/** The column that a choice names, with the scale or the order when there is more than one. */
@Composable
private fun nameOf(choice: Columns, look: TableLook): String {
    val column = choice.run { title ?: author ?: stars ?: finished ?: isbn }
        ?: return stringResource(R.string.columns_unused)
    val name = look.columns.getOrNull(column)?.ifEmpty { null } ?: stringResource(R.string.columns_nameless, column + 1)
    return when {
        choice.stars != null -> stringResource(R.string.columns_out_of, name, choice.outOf)
        choice.finished in look.eitherOrder ->
            stringResource(if (choice.dayFirst) R.string.columns_day_first else R.string.columns_month_first, name)
        else -> name
    }
}

@Composable
private fun FirstRow(look: TableLook, columns: Columns) {
    fun at(column: Int?) = column?.let(look.first::getOrNull).orEmpty()
    val stars = starsOf(at(columns.stars), columns.outOf)?.let {
        val given = NumberFormat.getInstance().format(it * columns.outOf / Best)
        stringResource(R.string.columns_first_stars, given, columns.outOf)
    }
    val finished = dayOf(at(columns.finished), columns.dayFirst)?.let {
        stringResource(
            R.string.counts_finished_on,
            DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(it)
        )
    }
    val about = listOfNotNull(at(columns.author).ifEmpty { null }, stars, finished)
    Card(Modifier.padding(horizontal = Side, vertical = 4.dp)) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(4.dp)) {
            Text(
                at(columns.title).ifEmpty { stringResource(R.string.columns_no_title) },
                style = MaterialTheme.typography.titleMedium
            )
            if (about.isNotEmpty()) SoftText(about.joinToString(". ", postfix = "."))
        }
    }
}
