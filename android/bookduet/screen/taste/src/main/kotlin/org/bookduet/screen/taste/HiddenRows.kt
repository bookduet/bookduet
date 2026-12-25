package org.bookduet.screen.taste

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.bookduet.library.Undo
import org.bookduet.store.Hidden
import org.bookduet.store.Tastes
import org.bookduet.ui.LinkText
import org.bookduet.ui.PlainRow

/** The rows of Discover the reader has put away. */
@Inject
class HiddenRows(private val tastes: Tastes) {
    private val rows: Flow<List<Hidden>> = tastes.hidden().map { all -> all.filter { it.kind == Hidden.Row } }

    val count: Flow<Int> = rows.map { it.size }

    suspend fun bringBack(): Undo {
        val before = rows.first()
        before.forEach { tastes.show(it) }
        return Undo { before.forEach { tastes.hide(it) } }
    }
}

@Composable
internal fun HiddenRowsRow(count: Int, onBack: () -> Unit) = PlainRow(
    stringResource(R.string.out_rows),
    text = pluralStringResource(R.plurals.out_rows_count, count, count)
) { LinkText(stringResource(R.string.out_back), onBack) }
