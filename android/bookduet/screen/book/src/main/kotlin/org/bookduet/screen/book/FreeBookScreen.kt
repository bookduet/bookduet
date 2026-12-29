package org.bookduet.screen.book

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.bookduet.library.Country
import org.bookduet.library.FreeBook
import org.bookduet.library.edition
import org.bookduet.library.format
import org.bookduet.library.minutes
import org.bookduet.library.yearsUntilFree
import org.bookduet.ui.ActionRow
import org.bookduet.ui.Heading
import org.bookduet.ui.LinkText
import org.bookduet.ui.MainButton
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.R as UiR
import org.bookduet.ui.RadioRow
import org.bookduet.ui.Side
import org.bookduet.ui.lengthText
import org.bookduet.ui.numberText
import org.bookduet.ui.percentText

/** How far the book is that the reader waits for. */
sealed interface Fetching {
    /** Null until it is known. */
    data class Busy(val fraction: Double? = null) : Fetching
    data object Failed : Fetching
}

data class FreeTaps(
    val rating: RatingWays,
    /** Gets it and opens it. */
    val onRead: (FreeBook) -> Unit,
    /** The reader has it already. */
    val onOpen: () -> Unit,
    val onReadings: (List<FreeBook>) -> Unit,
    val onGet: (FreeBook) -> Unit,
    val onAgain: () -> Unit,
    val onBack: () -> Unit
)

/** D9 */
@Composable
internal fun FreeBookScreen(state: ElsewhereState, fetching: Fetching?, year: Int, taps: FreeTaps) {
    val other = state.other
    val free = state.free
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    val text = free.texts.find { it.key == chosen } ?: free.texts.firstOrNull()
    Page("D9", stringResource(R.string.free_book), taps.onBack) {
        item { Head(other.title, other.author, other.cover, state.rating, taps.rating) }
        when {
            state.yours?.hasText == true && fetching == null -> item {
                Wide(
                    stringResource(R.string.read),
                    taps.onOpen
                )
            }
            text != null -> item { GetAndRead(text, fetching, taps.onRead) }
        }
        if (free.texts.isNotEmpty()) item { Heading(stringResource(R.string.where_from)) }
        free.texts.forEach { one ->
            item(key = one.key) {
                RadioRow(
                    one.library.name,
                    one == text,
                    { chosen = one.key },
                    text = listOfNotNull(one.edition, one.format.uppercase().ifEmpty { null }).joinToString(", ")
                )
            }
        }
        free.readings.groupBy { it.library.name }.forEach { (library, readings) ->
            item(key = "readings $library") { Readings(library, readings, taps) }
        }
        when {
            free.busy && !free.any -> item { Busy() }
            free.failed && !free.any -> item {
                Note(stringResource(R.string.free_silent))
                LinkText(stringResource(R.string.try_again), taps.onAgain, Modifier.padding(start = 8.dp))
            }
            !free.any -> item { Note(stringResource(R.string.free_gone)) }
        }
        item { Note(whyFree(state.country, free.authorDied, year)) }
    }
}

@Composable
private fun GetAndRead(text: FreeBook, fetching: Fetching?, onRead: (FreeBook) -> Unit) {
    if (fetching == Fetching.Failed) Note(stringResource(R.string.get_failed))
    val busy = fetching as? Fetching.Busy
    val said = when {
        busy?.fraction != null -> stringResource(R.string.getting_at, percentText(busy.fraction))
        busy != null -> stringResource(R.string.getting)
        fetching == Fetching.Failed -> stringResource(R.string.try_again)
        else -> stringResource(R.string.get_and_read)
    }
    Wide(said, { onRead(text) }, enabled = busy == null)
}

@Composable
private fun Wide(text: String, onClick: () -> Unit, enabled: Boolean = true) =
    MainButton(text, onClick, Modifier.padding(horizontal = Side, vertical = 12.dp), enabled)

@Composable
private fun Readings(library: String, readings: List<FreeBook>, taps: FreeTaps) {
    val first = readings.first()
    val which = if (readings.size > 1) {
        stringResource(R.string.one_of_readings, numberText(readings.size))
    } else {
        null
    }
    ActionRow(
        stringResource(R.string.library_audiobook, library),
        { taps.onReadings(readings) },
        text = listOfNotNull(first.minutes?.let { lengthText(it) }, which).joinToString(", ").ifEmpty { null },
        icon = UiR.drawable.ic_headphones
    ) { LinkText(stringResource(R.string.get), { taps.onGet(first) }) }
}

/** Only says a book is free in the reader's country when that is sure. */
@Composable
private fun whyFree(country: String, died: Int?, year: Int): String {
    val years = yearsUntilFree(country)
    val where = Country.inTextOf(country)
    return if (died != null && years != null && year - died > years) {
        stringResource(R.string.free_since_died, where, numberText(years))
    } else {
        stringResource(R.string.free_somewhere, where)
    }
}
