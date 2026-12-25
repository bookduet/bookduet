package org.bookduet.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.navigation3.runtime.NavEntry
import kotlinx.serialization.json.Json
import org.bookduet.nav.Go
import org.bookduet.nav.To

/** Where the reader has been, the last on top. Home is always at the bottom, so that going back ends there. */
@Stable
internal class Trail(val stack: SnapshotStateList<To>) : Go {

    /** The tab that is shown, or that the shown screen was opened from. */
    val tab: To.Tab get() = stack.last { it is To.Tab } as To.Tab

    fun isSheet(entry: NavEntry<To>) = stack.lastOrNull() is To.Sheet && entry.contentKey == stack.last().toString()

    override fun to(place: To) {
        when {
            place == stack.last() -> Unit
            // A tab starts afresh: what was opened from another one isn't under it.
            place is To.Tab -> {
                stack.removeRange(1, stack.size)
                if (place != To.Home) stack.add(place)
            }
            // Back where one was: the same screen is never there twice.
            place in stack -> stack.removeRange(stack.indexOf(place) + 1, stack.size)
            // Opened over a screen, not over the sheet it was chosen from.
            else -> {
                if (stack.last() is To.Sheet) stack.removeAt(stack.lastIndex)
                stack.add(place)
            }
        }
    }

    override fun back() {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
    }

    override fun instead(place: To) {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
        to(place)
    }
}

@Composable
internal fun rememberTrail(): Trail = rememberSaveable(saver = Kept) { Trail(mutableStateListOf(To.Home)) }

private val Kept = listSaver<Trail, String>(
    save = { trail -> trail.stack.map { Json.encodeToString(To.serializer(), it) } },
    restore = { kept -> Trail(kept.map { Json.decodeFromString(To.serializer(), it) }.toMutableStateList()) }
)
