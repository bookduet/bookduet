package org.bookduet.screen.reader

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.bookduet.library.SaidWord
import org.bookduet.ui.Chips
import org.bookduet.ui.Heading
import org.bookduet.ui.IconAction
import org.bookduet.ui.MainButton
import org.bookduet.ui.R as UiR
import org.bookduet.ui.RadioRow
import org.bookduet.ui.SheetContent
import org.bookduet.ui.Side
import org.bookduet.ui.SoftButton
import org.bookduet.ui.SoftText

/** E18: how [asked] is to be said. */
@Composable
internal fun SaidWrongSheet(asked: SaidWrong.Asked, taps: SaidWrongTaps) {
    // Null as long as it stays as it was.
    var chosen by rememberSaveable(asked.word) { mutableStateOf<String?>(null) }
    var own by rememberSaveable(asked.word) { mutableStateOf<String?>(null) }
    var inAll by rememberSaveable(asked.word) { mutableStateOf(false) }
    val known = asked.known
    val said = (own ?: chosen ?: known?.now)?.trim()?.takeIf { it.any(Char::isLetterOrDigit) }
    SheetContent("E18", null, Modifier.verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().padding(start = Side, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.how_said),
                Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleLarge
            )
            if (said != null) IconAction(UiR.drawable.ic_play, stringResource(UiR.string.play), { taps.hear(said) })
        }
        SoftText(
            stringResource(whatIsDone(asked)),
            Modifier.padding(horizontal = Side).semantics {
                // Not when it is done: a screen reader would talk while the word is heard.
                if (asked.doing != null) liveRegion = LiveRegionMode.Polite
            }
        )
        if (known != null) {
            Readings(known, chosen.takeIf { own == null } ?: known.now.takeIf { own == null }) { reading ->
                own = null
                chosen = reading
                taps.hear(reading)
            }
            OwnReading(own, onStart = { own = chosen ?: known.now }, onWrite = { own = it })
            Heading(stringResource(R.string.where_said))
            Chips(listOf(false, true), setOf(inAll), { WhereSaid(it) }, { inAll = it })
        }
        asked.problem?.let { Problem(it, onTry = taps::ask.takeIf { known == null }) }
        MainButton(
            stringResource(R.string.save),
            { said?.let { taps.keep(it, inAll) } },
            Modifier.padding(horizontal = Side, vertical = 8.dp),
            // For all books it may be what this one has already.
            enabled = said != null && asked.doing != SaidWrong.Doing.Keeping &&
                (said != known?.now || inAll && said != asked.word)
        )
    }
}

private fun whatIsDone(asked: SaidWrong.Asked) = when (asked.doing) {
    SaidWrong.Doing.Asking -> R.string.said_asking
    SaidWrong.Doing.Saying -> R.string.said_saying
    SaidWrong.Doing.Keeping -> R.string.said_keeping
    null -> if (asked.known == null) R.string.said_nothing_known else R.string.how_said_text
}

@Composable
private fun WhereSaid(inAll: Boolean) = stringResource(if (inAll) R.string.all_my_books else R.string.this_book)

@Composable
private fun Readings(known: SaidWord, chosen: String?, onChoose: (String) -> Unit) {
    val now = known.now
    RadioRow(now, chosen == now, { onChoose(now) }, text = stringResource(R.string.as_it_was_said))
    (known.others - now).forEach { reading -> RadioRow(reading, chosen == reading, { onChoose(reading) }) }
}

@Composable
private fun OwnReading(own: String?, onStart: () -> Unit, onWrite: (String) -> Unit) {
    RadioRow(
        stringResource(R.string.write_as_it_sounds),
        own != null,
        { if (own == null) onStart() },
        text = stringResource(R.string.for_foreign_names)
    )
    if (own != null) {
        OutlinedTextField(
            own,
            { onWrite(it.take(LongestSaid)) },
            Modifier.fillMaxWidth().padding(horizontal = Side),
            label = { Text(stringResource(R.string.as_it_sounds)) },
            singleLine = true
        )
    }
}

@Composable
private fun Problem(what: SaidWrong.Problem, onTry: (() -> Unit)?) {
    val text = when (what) {
        SaidWrong.Problem.NoAnswer -> R.string.said_no_answer
        SaidWrong.Problem.SignedOut -> R.string.said_signed_out
        SaidWrong.Problem.NoVoice -> R.string.said_no_voice
        SaidWrong.Problem.Other -> R.string.said_other
    }
    Text(
        stringResource(text),
        Modifier.padding(horizontal = Side, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.error
    )
    if (onTry != null) SoftButton(stringResource(R.string.try_again), onTry, Modifier.padding(horizontal = Side))
}

private const val LongestSaid = 200
