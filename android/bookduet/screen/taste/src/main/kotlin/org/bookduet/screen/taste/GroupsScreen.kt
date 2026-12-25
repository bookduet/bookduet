package org.bookduet.screen.taste

import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import org.bookduet.nav.PastPart
import org.bookduet.store.PastGroup
import org.bookduet.store.PastPartRow
import org.bookduet.ui.GroupTick
import org.bookduet.ui.MainButton
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.PlainRow
import org.bookduet.ui.R as UiR
import org.bookduet.ui.Tabs

data class CountsShown(
    val from: String,
    val parts: List<PastPartRow>,
    /** Whether the books nobody opened were bought: other histories have lists of wishes instead. */
    val bought: Boolean,
    /** Whether there is a server that titles are sent to. */
    val asksServer: Boolean = false
) {
    val books: Int get() = parts.sumOf { it.books }
    val counting: Int get() = parts.sumOf { it.counting }
}

/** What one can do on G3. */
interface GroupsActions {
    fun count(part: PastGroup, counts: Boolean)
    fun open(part: PastPart, group: PastGroup? = null)
    fun use()
    fun back()
}

@Composable
fun GroupsScreen(shown: CountsShown, work: Work, does: GroupsActions) {
    Page(
        "G3",
        stringResource(R.string.counts_title),
        does::back,
        bottom = { UseButton(shown.counting, work, does::use) }
    ) {
        item {
            Note(stringResource(R.string.counts_about, books(shown.books), shown.from))
            Tabs(PastPart.entries, PastPart.Groups, { partName(it) }, { if (it != PastPart.Groups) does.open(it) })
        }
        items(shown.parts, key = { it.part }) { row ->
            val name = groupName(row.part, shown.bought)
            PlainRow(
                name,
                Modifier.clickable(role = Role.Button) { does.open(PastPart.Books, row.part) },
                text = books(row.books),
                start = {
                    Tick(name, row.counting, row.books) { does.count(row.part, counts = row.counting < row.books) }
                }
            ) {
                Icon(
                    painterResource(UiR.drawable.ic_forward),
                    null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (shown.asksServer) item { Note(stringResource(R.string.counts_private)) }
    }
}

@Composable
internal fun UseButton(counting: Int, work: Work, onUse: () -> Unit) {
    if (work != Work()) WorkNote(work)
    MainButton(pluralStringResource(R.plurals.counts_use, counting, counting), onUse, enabled = !work.busy)
}

/** Ticked for all, dashed for some. A tap on a dash ticks all. */
@Composable
internal fun Tick(says: String, counting: Int, of: Int, onTap: () -> Unit) {
    val state = when (counting) {
        0 -> ToggleableState.Off
        of -> ToggleableState.On
        else -> ToggleableState.Indeterminate
    }
    GroupTick(state, onTap, Modifier.semantics { contentDescription = says })
}

@Composable
internal fun partName(part: PastPart): String = stringResource(
    when (part) {
        PastPart.Groups -> R.string.counts_groups
        PastPart.Authors -> R.string.counts_authors
        PastPart.Books -> R.string.counts_books
    }
)

@Composable
internal fun groupName(part: PastGroup, bought: Boolean): String = stringResource(
    when (part) {
        PastGroup.Read -> R.string.counts_read
        PastGroup.Started -> R.string.counts_started
        PastGroup.Children -> R.string.counts_children
        PastGroup.Unopened -> if (bought) R.string.counts_unopened else R.string.counts_unread
    }
)
