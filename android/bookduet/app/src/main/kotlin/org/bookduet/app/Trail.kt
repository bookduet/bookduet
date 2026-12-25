package org.bookduet.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.navigation3.runtime.NavEntry
import kotlinx.serialization.json.Json
import org.bookduet.nav.Go
import org.bookduet.nav.LibraryPart
import org.bookduet.nav.To

/** Where the reader has been, the last on top. Home is always at the bottom, so that going back ends there. */
@Stable
internal class Trail(val stack: SnapshotStateList<To>) : Go {

    /** The tab that is shown, or that the shown screen was opened from. */
    val tab: To.Tab get() = stack.last { it is To.Tab } as To.Tab

    override val below: To? get() = stack.getOrNull(stack.lastIndex - 1)

    /** Set while a book is shown beside the list it was opened from. */
    var wide by mutableStateOf(false)

    /**
     * Where in the trail the list is that a book on top was opened from, for a trail of [size]. Null when the top
     * isn't about a book, or fills the screen wherever it was opened.
     */
    fun listBeside(size: Int = stack.size): Int? {
        val list = stack.take(size).indexOfLast { !it.isAboutBook }
        return list.takeIf { it in 0..<size - 1 && (stack[it] is To.Tab || stack[it] is To.InTab) }
    }

    private val To.isAboutBook get() = this is To.Book || this is To.AboutBook || this is To.Editions ||
        this is To.Scores || this is To.Narrators

    fun isSheet(entry: NavEntry<To>): Boolean {
        val top = stack.lastOrNull() as? To.Sheet ?: return false
        // The library keeps to itself how it makes a key of a place.
        return entry.contentKey == NavEntry<To>(top) {}.contentKey
    }

    override fun to(place: To) {
        when {
            place == stack.last() -> Unit
            // A tab starts afresh: what was opened from another one isn't under it.
            place is To.Tab -> {
                stack.removeRange(1, stack.size)
                // One of the reader's lists was chosen from all of them, and going back leads there.
                if (place is To.Library && place.list != null) stack.add(To.Library(LibraryPart.Lists))
                if (place != To.Home) stack.add(place)
            }
            // The page of a book is there once: it goes on with what it is asked for now.
            place is To.Read && pageOf(place.work) >= 0 -> goOn(pageOf(place.work), place)
            // Back where one was: the same screen is never there twice.
            place in stack -> stack.removeRange(stack.indexOf(place) + 1, stack.size)
            // Opened over a screen, not over the sheet it was chosen from.
            else -> {
                if (stack.last() is To.Sheet) stack.removeAt(stack.lastIndex)
                // Beside a list, another book takes the place of the one that is shown.
                if (wide && place is To.Book) listBeside()?.let { stack.removeRange(it + 1, stack.size) }
                stack.add(place)
            }
        }
    }

    /** Asks the page [at] this step for [place], which may be the same as before. */
    private fun goOn(at: Int, place: To.Read) {
        val before = stack[at] as To.Read
        stack.removeRange(at, stack.size)
        stack.add(if (place == before.copy(again = 0)) place.copy(again = before.again + 1) else place)
    }

    private fun pageOf(work: Long) = stack.indexOfFirst { it is To.Read && it.work == work }

    override fun back() {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
    }

    override fun instead(place: To) {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
        to(place)
    }
}

@Composable
internal fun rememberTrail(atFirst: List<To>): Trail =
    rememberSaveable(saver = Kept) { Trail(atFirst.toMutableStateList()) }

private val Kept = listSaver<Trail, String>(
    save = { trail -> trail.stack.map { Json.encodeToString(To.serializer(), it) } },
    restore = { kept -> Trail(kept.map { Json.decodeFromString(To.serializer(), it) }.toMutableStateList()) }
)
