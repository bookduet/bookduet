package org.bookduet.screen.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.bookduet.library.Listable
import org.bookduet.library.OwnLists
import org.bookduet.store.BookList
import org.bookduet.ui.ActionRow
import org.bookduet.ui.IconAction
import org.bookduet.ui.MainButton
import org.bookduet.ui.R as UiR
import org.bookduet.ui.SheetContent
import org.bookduet.ui.Side
import org.bookduet.ui.TickRow

/** Each list, and whether it has all of the books. */
data class AddToListState(val lists: List<Pair<BookList, Boolean>>)

class AddToListViewModel(private val lists: OwnLists, private val books: Listable) : ViewModel() {
    val state: StateFlow<AddToListState?> = combine(lists.all, lists.with(books)) { all, with ->
        AddToListState(all.map { it.list to (it.list.id in with) })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), null)

    /** The sheet may be closed right after a tick, which counts all the same. */
    fun tick(list: Long, on: Boolean) {
        viewModelScope.launch(NonCancellable) { if (on) lists.add(list, books) else lists.take(list, books) }
    }

    /** Makes a list with the books on it. */
    suspend fun make(name: String) {
        val list = lists.make(name)
        if (books.count > 0) lists.add(list, books)
    }
}

/** B12. A tick counts at once. With [only] a new list to make, that is all it asks. */
@Composable
fun AddToList(
    state: AddToListState,
    only: Boolean,
    onTick: (Long, Boolean) -> Unit,
    onMake: suspend (String) -> Unit,
    onDone: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var naming by rememberSaveable { mutableStateOf(only) }
    var name by rememberSaveable { mutableStateOf("") }
    var making by remember { mutableStateOf(false) }
    fun make(leave: Boolean) {
        // A second tap would make it again, and lead back twice.
        if (making) return
        making = true
        scope.launch {
            if (name.isNotBlank()) onMake(name)
            if (leave) {
                onDone()
            } else {
                name = ""
                naming = false
                making = false
            }
        }
    }
    SheetContent("B12", stringResource(if (only) R.string.new_list else R.string.add_to_list)) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            if (!only) {
                state.lists.forEach { (list, on) -> TickRow(nameOf(list), on, { onTick(list.id, it) }) }
            }
            if (naming) {
                TypedName(name, { name = it }, { make(leave = only) })
            } else {
                ActionRow(stringResource(R.string.new_list), { naming = true }, icon = UiR.drawable.ic_add)
            }
        }
        MainButton(
            stringResource(R.string.done),
            { make(leave = true) },
            Modifier.padding(horizontal = Side, vertical = 12.dp)
        )
    }
}

/** Asks for another name, and gives it when the reader is done. */
@Composable
internal fun NameField(before: String, onDone: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(before) }
    val done = { onDone(name.ifBlank { before }) }
    TypedName(name, { name = it }, done, onTick = done)
}

@Composable
private fun TypedName(name: String, onChange: (String) -> Unit, onDone: () -> Unit, onTick: (() -> Unit)? = null) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(focus) { focus.requestFocus() }
    OutlinedTextField(
        name,
        onChange,
        Modifier.fillMaxWidth().padding(horizontal = Side, vertical = 8.dp).focusRequester(focus),
        label = { Text(stringResource(R.string.list_name)) },
        singleLine = true,
        trailingIcon = onTick?.let { { IconAction(UiR.drawable.ic_check, stringResource(R.string.done), it) } },
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions { onDone() }
    )
}
