package org.bookduet.sharing

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import org.bookduet.library.history.Histories
import org.bookduet.library.history.KnownPast
import org.bookduet.library.history.SourceHistory
import org.bookduet.server.SharedBook
import org.bookduet.server.SharedBooks
import org.bookduet.server.SharedHistory
import org.bookduet.server.SharedNow
import org.bookduet.sources.SourceProblem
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

    /** False when one was changed in this very moment: the next time will do. */
    internal suspend fun share(now: SharedNow, there: SharedBooks, ledger: Ledger): Boolean =
        Exchange(now, there, ledger).run()

    /** A history as the phone has it, or none yet. */
    private class Mine(val import: Import?, val known: List<KnownPast>) {
        /** That a single book isn't for the reader goes with their stars. */
        val books = known
            .filter { import?.format != Import.Said || it.counts || it.book.finished || it.book.stars != null }
            .map { it.shared() }

        /** Without the server's own names: it finds out by itself which books these are. */
        val digest = digestOf(books.map { it.copy(key = null) })
    }

    /** Which of the phone's histories is which there. */
    private inner class Links(private val ledger: Ledger) {
        var all = emptyList<Link>()
            private set

        suspend fun read() {
            all = ledger.of<List<Link>>(Area) { here, copied -> here ?: ofCopy(copied) }.orEmpty()
        }

        /** The histories came with the copy, and are known by what is in them. */
        private suspend fun ofCopy(links: List<Link>): List<Link> {
            val left = all().filter { it.done }.map { mine(it.id) }.toMutableList()
            return links.mapNotNull { link ->
                val isSaid = link.id == null
                val mine = left.find { (it.import?.format == Import.Said) == isSaid && it.digest == link.here }
                left -= listOfNotNull(mine).toSet()
                mine?.let { link.copy(import = it.import?.id) }
            }
        }

        suspend fun note(old: Link?, new: Link?) {
            all = all - listOfNotNull(old).toSet() + listOfNotNull(new)
            ledger.note(Area, all)
        }

        /** The histories that nobody shares yet. What a server knows of its books isn't for another server. */
        suspend fun without() = all().filter { one -> one.format !in NotShared && all.none { it.import == one.id } }

        /** One of these that has the same books: one that is in use first. */
        suspend fun without(theirs: SharedHistory): Mine? {
            val all = without().filter { it.format == theirs.format }.sortedByDescending { it.done }.map { mine(it.id) }
            // An empty one was about to be filled when the app was closed.
            return all.same(theirs.books) ?: all.find { it.books.isEmpty() && it.import?.done == true }
        }

        /** The one that is shared already of the same books: a copy may bring back a history that the phone has. */
        suspend fun twinOf(one: Mine): Mine? =
            all.filter { it.id != null }.map { mine(it.import) }.filter { it.import?.format == one.import?.format }
                .same(one.books)

        /**
         * Two of the same on the phone become the [shared] one, which is the newer. False when the reader has changed
         * that in this very moment.
         */
        suspend fun join(shared: Mine, copied: Mine): Boolean {
            val all = shared.books.with(copied.books)
            val import = checkNotNull(shared.import)
            val isJoined = all.toSet() == shared.books.toSet() ||
                histories.take(import.id, import.format, "", all.map { it.known() }, shared.known) != null
            if (isJoined) histories.join(checkNotNull(copied.import).id, into = import.id)
            return isJoined
        }

        private fun List<Mine>.same(books: List<SharedBook>) =
            find { it.books.isNotEmpty() && it.books.isSameHistoryAs(books) }
    }

    private inner class Exchange(
        private val now: SharedNow,
        private val there: SharedBooks,
        ledger: Ledger
    ) {
        private val links = Links(ledger)
        private var isDone = true

        /** Those that were taken out on the phone, and are gone there too by now. */
        private val taken = mutableSetOf<Long>()

        suspend fun run(): Boolean {
            links.read()
            each { single() }
            links.all.filter { it.id != null }.forEach { each { known(it) } }
            now.histories.filter { one -> links.all.none { it.id == one.id } && one.id !in taken }
                .forEach { each { news(it) } }
            links.without().filter { it.done }.forEach { each { begin(it) } }
            return isDone
        }

        /** One that the server can't take doesn't keep the others from it. */
        private suspend fun each(what: suspend () -> Unit) = try {
            what()
        } catch (_: SourceProblem.Broken) {
            // It can't a minute later either.
        } catch (_: SourceProblem.NotFound) {
            isDone = false
        }

        /** What was said of single books has no name, so it is always the same one. */
        private suspend fun single() {
            val old = links.all.find { it.id == null }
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
                    links.note(link, null)
                }
                !isHere && theirs != null && links.without(there.history(id)) == null -> {
                    there.remove(id)
                    taken += id
                    links.note(link, null)
                }
                // The reader took it out and brought it again, or the server lost its own: they meet again.
                else -> links.note(link, null)
            }
        }

        private suspend fun news(one: SharedNow.History) {
            val theirs = there.history(one.id)
            if (theirs.books.isEmpty()) return
            val same = links.without(theirs)
            // The reader is still looking through it. Once it is in use they meet.
            if (same?.import?.done == false) return
            take(null, one.id, same ?: mine(null), theirs, same?.books.orEmpty().with(theirs.books))
        }

        private suspend fun begin(import: Import) {
            val mine = mine(import.id)
            if (mine.books.isEmpty()) return
            links.twinOf(mine)?.let {
                if (!links.join(it, mine)) isDone = false
                return
            }
            val told = there.begin(shared(mine))
            links.note(null, Link(checkNotNull(told.id), import.id, told.digest, mine.digest))
        }

        private suspend fun compare(old: Link?, id: Long?, import: Long?, digest: String) {
            // First theirs, which takes a while: what the reader changes here meanwhile is not to be lost.
            val theirs = if (digest == old?.there) null else there.history(id)
            val mine = mine(import)
            val isNews = old == null || old.here != mine.digest
            when {
                // The reader took it out just now.
                import != null && mine.import == null -> isDone = false
                theirs == null -> if (isNews) tell(old, id, mine, digest)
                isNews -> take(old, id, mine, theirs, mine.books.with(theirs.books))
                else -> take(old, id, mine, theirs, theirs.books)
            }
        }

        private suspend fun tell(old: Link?, id: Long?, mine: Mine, based: String) {
            val told = there.keep(id, shared(mine).copy(based = based))
            if (told == null) isDone = false else links.note(old, Link(id, mine.import?.id, told.digest, mine.digest))
        }

        /**
         * Has [all] here, and there too when that isn't [theirs]. First here: when the server can't be told now, both
         * meet again, and nothing is lost.
         */
        private suspend fun take(old: Link?, id: Long?, mine: Mine, theirs: SharedHistory, all: List<SharedBook>) {
            val new = if (all.toSet() == mine.books.toSet()) mine else taken(mine, theirs, all)
            val digest = checkNotNull(theirs.digest)
            when {
                // The reader changed it here in this very moment.
                new == null -> isDone = false
                all.toSet() == theirs.books.toSet() -> links.note(old, Link(id, new.import?.id, digest, new.digest))
                else -> tell(old, id, new, digest)
            }
        }

        private suspend fun taken(mine: Mine, theirs: SharedHistory, all: List<SharedBook>): Mine? =
            histories.take(mine.import?.id, theirs.format, theirs.name, all.map { it.known() }, mine.known)
                ?.let { taken -> Mine(all().find { it.id == taken.import }, taken.all) }
    }

    private suspend fun all() = imports.all().first()

    private suspend fun mine(import: Long?): Mine {
        val found = import?.let { all().find { one -> one.id == it } }
        return Mine(found, found?.let { histories.known(it.id) }.orEmpty())
    }

    private fun shared(mine: Mine) = SharedHistory(
        format = mine.import?.format ?: Import.Said,
        name = mine.import?.let(histories::nameFor).orEmpty(),
        buys = mine.import != null && histories.buys(mine.import.format),
        books = mine.books
    )

    private companion object {
        const val Area = "histories"
        val NotShared = setOf(Import.Liked, Import.Said, SourceHistory.Format)
    }
}
