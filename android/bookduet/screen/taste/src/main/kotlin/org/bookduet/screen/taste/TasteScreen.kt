package org.bookduet.screen.taste

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.bookduet.store.Taste
import org.bookduet.ui.Card
import org.bookduet.ui.Chips
import org.bookduet.ui.ChoiceSheet
import org.bookduet.ui.GoRow
import org.bookduet.ui.Heading
import org.bookduet.ui.IconAction
import org.bookduet.ui.MainButton
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.R as UiR
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText
import org.bookduet.ui.ValueRow

private val Popularity =
    listOf(R.string.taste_popular_0, R.string.taste_popular_1, R.string.taste_popular_2, R.string.taste_popular_3)

/** What one can do on G1. */
interface TasteActions {
    fun words(text: String)
    fun popular(much: Int)
    fun remove(taste: Taste)
    fun add(liked: Boolean)
    fun bring()
    fun keptOut()
    fun back()
}

@Composable
fun TasteScreen(taste: TasteShown, does: TasteActions) {
    var writing by rememberSaveable { mutableStateOf(false) }
    var choosing by rememberSaveable { mutableStateOf(false) }
    Page("G1", stringResource(R.string.taste_your_taste), does::back) {
        item {
            Note(stringResource(R.string.taste_only))
        }
        item { Tastes(stringResource(R.string.taste_like), taste.liked, does::remove) { does.add(liked = true) } }
        item { Tastes(stringResource(R.string.taste_never), taste.never, does::remove) { does.add(liked = false) } }
        item {
            Heading(stringResource(R.string.taste_words))
            Words(taste.words) { writing = true }
        }
        item {
            ValueRow(
                stringResource(R.string.taste_popular),
                stringResource(Popularity[taste.popular.coerceIn(Popularity.indices)]),
                { choosing = true }
            )
            GoRow(
                stringResource(R.string.taste_bring),
                does::bring,
                text = taste.history?.let { (count, from) ->
                    stringResource(R.string.taste_from, books(count), from.distinct().joinToString(", "))
                },
                icon = UiR.drawable.ic_import
            )
            GoRow(
                stringResource(R.string.taste_not_mine_title),
                does::keptOut,
                text = pluralStringResource(R.plurals.taste_kept_out, taste.keptOut, taste.keptOut),
                icon = UiR.drawable.ic_eye_off
            )
        }
    }
    if (writing) WordsSheet(taste.words, does::words) { writing = false }
    if (choosing) {
        ChoiceSheet(
            stringResource(R.string.taste_popular),
            Popularity.indices.toList(),
            taste.popular,
            { stringResource(Popularity[it]) },
            does::popular
        ) { choosing = false }
    }
}

@Composable
private fun Words(words: String, onWrite: () -> Unit) = Card(Modifier.padding(horizontal = Side, vertical = 4.dp)) {
    Row(
        Modifier.clickable(onClick = onWrite).padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (words.isEmpty()) {
            SoftText(stringResource(R.string.taste_words_empty), Modifier.weight(1f))
        } else {
            Text(words, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        }
        IconAction(UiR.drawable.ic_pen, stringResource(R.string.taste_words), onWrite)
    }
}

/** Every chip is on: a tap takes it away. The last one adds another. */
@Composable
private fun Tastes(title: String, tastes: List<Taste>, onRemove: (Taste) -> Unit, onAdd: () -> Unit) {
    val add = stringResource(R.string.taste_add)
    Heading(title)
    Chips(
        tastes + null,
        tastes.toSet(),
        { it?.name ?: add },
        { if (it == null) onAdd() else onRemove(it) },
        wrap = true
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WordsSheet(words: String, onSave: (String) -> Unit, onClose: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(words) }
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.imePadding().padding(horizontal = Side).padding(bottom = 16.dp)) {
            OutlinedTextField(
                text,
                { text = it.take(LongestWords) },
                Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.taste_words)) },
                supportingText = { Text(stringResource(R.string.taste_words_hint)) },
                minLines = 3
            )
            MainButton(stringResource(R.string.taste_save), {
                onSave(text)
                onClose()
            }, Modifier.padding(top = 12.dp))
        }
    }
}

private const val LongestWords = 1_000
