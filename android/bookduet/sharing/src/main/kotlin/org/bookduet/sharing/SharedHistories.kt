package org.bookduet.sharing

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import org.bookduet.library.history.Histories
import org.bookduet.library.history.SourceHistory
import org.bookduet.server.SharedBook
import org.bookduet.server.SharedBooks
import org.bookduet.server.SharedHistory
import org.bookduet.server.SharedNow
import org.bookduet.store.Import
import org.bookduet.store.Imports

/** A history that both have: what each called it, and what it was when they agreed. */
@Serializable
internal data class Link(
    /** Null for what the reader said of single books: there is only one of these. */
    val id: Long?,
    val import: Long?,
    val there: String,
    val here: String
)

/** What was read before: the histories that the reader brought to either, and what they said of single books. */
@Inject
class SharedHistories(private val imports: Imports, private val histories: Histories) {

    /** False when one was changed there in this very moment: the next time will do. */
    internal suspend fun share(now: SharedNow, there: SharedBooks, ledger: Ledger): Boolean =
        Exchange(now, there, ledger).run()

    private inner class Exchange(
        private val now: SharedNow,
        private val there: SharedBooks,
        private val ledger: Ledger
    ) {
        private var links = emptyList<Link>()
        private var isDone = true

        suspend fun run(): Boolean {
            links = ledger.of<List<Link>>(Area).orEmpty()
            single()
            links.filter { it.id != null }.forEach { known(it) }
            now.histories.filter { one -> links.none { it.id == one.id } && one.id !in taken }.forEach { news(it) }
            unlinked().forEach { begin(it) }
            return isDone
        }

        /** Those that were taken out on the phone, and are gone there too by now. */
        private val taken = mutableSetOf<Long>()

        /** Those that nobody shares yet. What a server knows of its books isn't for another server. */
        private suspend fun unlinked() = all().filter { one ->
            one.done && one.format !in NotShared && links.none { it.import == one.id }
        }

        private suspend fun note(old: Link?, new: Link?) {
            links = links - listOfNotNull(old).toSet() + listOfNotNull(new)
            ledger.note(Area, links)
        }

        /** What was said of single books has no name, so it is always the same one. */
        private suspend fun single() {
            val old = links.find { it.id == null }
            val import = all().find { it.format == Import.Said }?.id
            compare(old, null, import, now.said)
        }

        private suspend fun known(link: Link) {
            val id = checkNotNull(link.id)
            val theirs = now.histories.find { it.id == id }
            val isHere = all().any { it.id == link.import }
            when {
                isHere && theirs != null -> compare(link, id, link.import, theirs.digest)
                isHere && id in now.removed -> {
                    histories.remove(checkNotNull(link.import))
                    note(link, null)
                }
                !isHere && theirs != null && unlinked().none { it.format == theirs.format } -> {
                    there.remove(id)
                    taken += id
                    note(link, null)
                }
                // It came back from a copy under another number, or the server lost its own: they meet again.
                else -> note(link, null)
            }
        }

        private suspend fun news(one: SharedNow.History) {
            val theirs = there.history(one.id)
            if (theirs.books.isEmpty()) return
            val same = unlinked().filter { it.format == one.format }
                .find { mine(it.id).isSameHistoryAs(theirs.books) }
            take(null, one.id, same?.id, theirs, same?.let { mine(it.id) }.orEmpty().with(theirs.books))
        }

        private suspend fun begin(import: Import) {
            val mine = mine(import.id).ifEmpty { return }
            val told = there.begin(shared(import, mine))
            note(null, Link(checkNotNull(told.id), import.id, told.digest, digestOf(mine)))
        }

        private suspend fun compare(old: Link?, id: Long?, import: Long?, digest: String) {
            // First theirs, which takes a while: what the reader changes here meanwhile is not to be lost.
            val theirs = if (digest == old?.there) null else there.history(id)
            val mine = mine(import)
            val isNews = old == null || old.here != digestOf(mine)
            when {
                theirs == null -> if (isNews) tell(old, id, import, mine, digest)
                isNews -> take(old, id, import, theirs, mine.with(theirs.books))
                else -> take(old, id, import, theirs, theirs.books)
            }
        }

        private suspend fun tell(old: Link?, id: Long?, import: Long?, mine: List<SharedBook>, based: String) {
            val told = there.keep(id, shared(all().find { it.id == import }, mine).copy(based = based))
            if (told == null) isDone = false else note(old, Link(id, import, told.digest, digestOf(mine)))
        }

        /**
         * Has [all] here, and there too when that isn't [theirs]. First here: when the server can't be told now, both
         * meet again, and nothing is lost.
         */
        private suspend fun take(old: Link?, id: Long?, import: Long?, theirs: SharedHistory, all: List<SharedBook>) {
            val isHere = all.toSet() == mine(import).toSet()
            val new = if (isHere) import
            else histories.take(import, theirs.format, theirs.name, all.map { it.known() })
            val now = mine(new)
            val digest = checkNotNull(theirs.digest)
            if (all.toSet() == theirs.books.toSet()) note(old, Link(id, new, digest, digestOf(now)))
            else tell(old, id, new, now, digest)
        }
    }

    private suspend fun all() = imports.all().first()

    /** That a single book isn't for the reader goes with their stars. */
    private suspend fun mine(import: Long?): List<SharedBook> {
        val known = import?.let { histories.known(it) }.orEmpty()
        val isSaid = import != null && all().any { it.id == import && it.format == Import.Said }
        return known.filter { !isSaid || it.counts || it.book.finished || it.book.stars != null }.map { it.shared() }
    }

    private fun shared(import: Import?, books: List<SharedBook>) = SharedHistory(
        format = import?.format ?: Import.Said,
        name = import?.let(histories::nameFor).orEmpty(),
        buys = import != null && histories.buys(import.format),
        books = books
    )

    private companion object {
        const val Area = "histories"
        val NotShared = setOf(Import.Liked, Import.Said, SourceHistory.Format)
    }
}
