package org.bookduet.screen.library

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.bookduet.store.BookList
import org.bookduet.store.CountedList
import org.bookduet.ui.ActionRow
import org.bookduet.ui.GoRow
import org.bookduet.ui.R as UiR
import org.bookduet.ui.booksText
import org.bookduet.ui.numberText

@Composable
internal fun nameOf(list: BookList) = if (list.wanted) stringResource(R.string.want_to_read) else list.name

/** B10, below its frame. */
@Composable
fun ListsPart(state: ListsState, text: String, onOpen: (Long) -> Unit, onNotMyTaste: () -> Unit, onNew: () -> Unit) {
    val named = state.lists.map {
        nameOf(
            it.list
        ) to it
    }.filter { (name) -> name.contains(text.trim(), ignoreCase = true) }
    val notMyTaste = stringResource(R.string.not_my_taste)
    LazyVerticalGrid(RowCells, Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
        items(named, key = { (_, counted) -> counted.list.id }) { (name, counted) ->
            GoRow(name, { onOpen(counted.list.id) }, text = textOf(counted), icon = UiR.drawable.ic_bookmark)
        }
        if (notMyTaste.contains(text.trim(), ignoreCase = true)) {
            item {
                val count = state.notMyTaste
                GoRow(
                    notMyTaste,
                    onNotMyTaste,
                    text = pluralStringResource(R.plurals.books_refused, count, numberText(count)),
                    icon = UiR.drawable.ic_person
                )
            }
        }
        item { ActionRow(stringResource(R.string.new_list), onNew, icon = UiR.drawable.ic_add) }
    }
}

@Composable
private fun textOf(counted: CountedList): String {
    val all = counted.yours + counted.notYours
    return if (counted.notYours == 0) {
        booksText(all)
    } else {
        pluralStringResource(R.plurals.books_not_yours, all, numberText(all), numberText(counted.notYours))
    }
}
