package org.bookduet.screen.reader.words

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.unit.dp
import java.util.Locale
import org.bookduet.screen.reader.R
import org.bookduet.screen.reader.nameOf
import org.bookduet.screen.reader.sizeOf
import org.bookduet.ui.ChoiceSheet
import org.bookduet.ui.GoRow
import org.bookduet.ui.LinkText
import org.bookduet.ui.Page
import org.bookduet.ui.PlainRow
import org.bookduet.ui.ProgressLine
import org.bookduet.ui.R as UiR
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText
import org.bookduet.ui.SwitchRow

/** Everything H12 shows. */
internal data class DictionariesNow(
    val onPhone: List<Dictionary>,
    val offered: List<Offered>,
    val fetching: Map<String, Double>,
    val translateTo: String,
    val online: Boolean
)

/** What can be done on H12. */
internal class DictionariesDo(
    val get: (Offered) -> Unit,
    val remove: (Dictionary) -> Unit,
    val add: () -> Unit,
    val translateTo: (String) -> Unit,
    val online: (Boolean) -> Unit
)

/** How many of the others are shown before the reader asks for more. */
private const val AtFirst = 3

/** H12 */
@Composable
internal fun DictionariesScreen(now: DictionariesNow, act: DictionariesDo, onBack: () -> Unit) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var all by rememberSaveable { mutableStateOf(false) }
    val toggle = { id: String -> open = id.takeIf { it != open } }
    Page("H12", stringResource(R.string.dictionaries), onBack) {
        items(now.onPhone.size, { "phone ${now.onPhone[it].id}" }) { index ->
            val one = now.onPhone[index]
            Row(
                nameOf(one),
                stringResource(R.string.on_phone, sizeOf(one.bytes)),
                { toggle(one.id) },
                one.id == open,
                one.about
            ) {
                LinkText(stringResource(R.string.remove), { act.remove(one) })
            }
        }
        val offered = if (all) now.offered else now.offered.take(AtFirst)
        items(offered.size, { "offered ${offered[it].id}" }) { index ->
            val one = offered[index]
            Row(
                nameOf(one.from, one.to),
                sizeOf(one.bytes),
                { toggle(one.id) },
                one.id == open,
                stringResource(R.string.offered_about)
            ) {
                if (one.id !in now.fetching) LinkText(stringResource(R.string.get), { act.get(one) })
            }
            now.fetching[one.id]?.let { ProgressLine(it.toFloat(), Modifier.padding(horizontal = Side)) }
        }
        if (offered.size < now.offered.size) {
            item {
                LinkText(
                    stringResource(R.string.more_languages),
                    { all = true },
                    Modifier.padding(horizontal = 8.dp)
                )
            }
        }
        item {
            GoRow(
                stringResource(R.string.add_dictionary),
                act.add,
                text = stringResource(R.string.stardict_file),
                icon = UiR.drawable.ic_add
            )
        }
        item {
            GoRow(stringResource(R.string.translate_to), { choosing = true }, value = languageName(now.translateTo))
        }
        item {
            SwitchRow(
                stringResource(R.string.ask_wiktionary),
                now.online,
                act.online,
                text = stringResource(R.string.ask_wiktionary_text)
            )
        }
    }
    if (choosing) {
        ChoiceSheet(
            stringResource(R.string.translate_to),
            Offered.All.map { it.to }.distinct(),
            now.translateTo,
            { languageName(it) },
            act.translateTo
        ) { choosing = false }
    }
}

/** Tapping the name says who made the dictionary and under which licence. */
@Composable
private fun Row(
    name: String,
    text: String,
    onTap: () -> Unit,
    open: Boolean,
    about: String,
    end: @Composable () -> Unit
) {
    Column {
        PlainRow(name, Modifier.clickable(onClick = onTap), text) { end() }
        if (open) {
            SoftText(
                AnnotatedString.fromHtml(about, linkInteractionListener = {}).text,
                Modifier.padding(horizontal = Side).padding(bottom = Side / 2)
            )
        }
    }
}

@Composable
internal fun nameOf(one: Dictionary): String = one.name ?: nameOf(one.from.orEmpty(), one.to.orEmpty())

/** A dictionary that explains its own language is named in it. */
@Composable
private fun nameOf(from: String, to: String): String = when {
    from != to -> stringResource(R.string.from_to, languageName(from), languageName(to))
    from == "ru" -> stringResource(R.string.dictionary_ru)
    else -> Locale.forLanguageTag(from).let { it.getDisplayLanguage(it).replaceFirstChar(Char::uppercase) }
}

private fun languageName(code: String): String =
    Locale.forLanguageTag(code).displayLanguage.replaceFirstChar(Char::uppercase)
