package org.bookduet.screen.settings.backup

import androidx.room.withTransaction
import dev.zacsweers.metro.Inject
import java.io.InputStream
import java.time.Clock
import org.bookduet.sources.Sources
import org.bookduet.store.BookList
import org.bookduet.store.Connected
import org.bookduet.store.Copying
import org.bookduet.store.DuetDatabase
import org.bookduet.store.Hidden
import org.bookduet.store.Import
import org.bookduet.store.Listed
import org.bookduet.store.Mark
import org.bookduet.store.Named
import org.bookduet.store.Other
import org.bookduet.store.Reading
import org.bookduet.store.Setting
import org.bookduet.store.Shared
import org.bookduet.store.Taste
import org.bookduet.store.markOfCopy
import org.bookduet.store.readable

/**
 * Joins a copy with what is on this phone. Of two versions of one thing the newer stays, and nothing that only one of
 * them has is lost. Settings and tastes carry no time: those chosen here stay. All of it is put back, or nothing.
 */
@Inject
class Restore(
    private val database: DuetDatabase,
    private val reader: CopyReader,
    private val sources: Sources,
    private val clock: Clock
) {
    suspend fun from(copy: InputStream): CopySeen = database.withTransaction { reader.read(copy, Joining()) }

    @Suppress("TooManyFunctions") // One for each part of a copy.
    private inner class Joining : CopyTaker {
        private val rows: Copying = database.copying()

        /** The work that each book of the copy turned out to be. */
        private val found = mutableMapOf<Named, Long>()

        private suspend fun worksOf(books: List<CopiedName>, sure: Map<Named, Long> = emptyMap()): List<Long> {
            val named = books.map { it.named() }
            return rows.worksOf(named, clock.millis(), found + sure).also { found += named.zip(it) }
        }

        /** A book that was renamed since then is known by its marks and sittings. */
        private suspend fun sameMade(books: List<CopiedBook>): Map<Named, Long> {
            val marks = rows.marksNamed(
                books.flatMap { book -> book.marks.map { it.id } }
            ).associate { it.id to it.work }
            val sittings = rows.sittingsNamed(books.flatMap { book -> book.sittings.map { it.id } })
                .associate { it.id to it.work }
            return books.mapNotNull { book ->
                val work = book.marks.firstNotNullOfOrNull { marks[it.id] }
                    ?: book.sittings.firstNotNullOfOrNull { sittings[it.id] }
                work?.let { book.book.named() to it }
            }.toMap()
        }

        override suspend fun books(books: List<CopiedBook>) {
            val works = worksOf(books.map { it.book }, sameMade(books))
            val both = books.zip(works)
            joinReadings(both, works)
            val places = rows.places(works).associateBy { Triple(it.work, it.device, it.kind) }
            rows.putPlaces(
                both.flatMap { (book, work) -> book.places.map { it.of(work) } }
                    .newest({ Triple(it.work, it.device, it.kind) }, places) { it.seenAt }
            )
            val sameHere = rows.marksNamed(both.flatMap { (book, _) -> book.marks.map { it.id } }).map { it.id }.toSet()
            val here = rows.marks(works).groupBy({ it.work }, { it.id })
            val marks = both.flatMap { (book, work) -> book.marks.map { it.of(work) } }
                .map { if (it.id in sameHere) it else it.copy(id = markOfCopy(it.id, here[it.work].orEmpty())) }
            val marksHere = rows.marksNamed(marks.map { it.id }).associateBy { it.id }
            rows.putMarks(marks.newest({ it.id }, marksHere) { it.touchedAt })
            val sittings = both.flatMap { (book, work) -> book.sittings.map { it.of(work) } }
            val sittingsHere = rows.sittingsNamed(sittings.map { it.id }).associateBy { it.id }
            rows.putSittings(sittings.newest({ it.id }, sittingsHere) { it.endedAt })
        }

        private suspend fun joinReadings(both: List<Pair<CopiedBook, Long>>, works: List<Long>) {
            val here = rows.readings(works).associateBy { it.work }.toMutableMap()
            both.forEach { (book, work) ->
                val copied = book.reading?.of(work) ?: return@forEach
                here[work] = here[work]?.joinedWith(copied) ?: copied
            }
            rows.putReadings(here.values.toList())
            // The library sorts by this, and the book may be in it already.
            here.values.forEach { reading -> reading.openedAt?.let { rows.opened(reading.work, it) } }
        }

        /** A name can be given twice: the time a list was made tells more. */
        override suspend fun lists(lists: List<CopiedList>) {
            val left = rows.lists().toMutableList()
            fun take(which: (BookList) -> Boolean) = left.find(which)?.also { left -= it }?.id
            val same = lists.associateWith { list ->
                take { if (list.wanted) it.wanted else !it.wanted && it.name == list.name && it.madeAt == list.madeAt }
            }
            lists.forEach { list ->
                val id = same[list] ?: take { !list.wanted && !it.wanted && it.name == list.name }
                fill(id ?: database.lists().make(BookList(0, list.name, list.wanted, list.madeAt)), list.books)
            }
        }

        private suspend fun fill(id: Long, books: List<CopiedListed>) {
            // SQLite takes two empty numbers for different ones, so what is there already is left out here.
            val here = rows.listed(id).map { it.work to it.other }.toMutableSet()
            val (yours, others) = books.partition { it.elsewhere == null }
            val works = worksOf(yours.map { it.book })
            val all = yours.zip(works) { book, work -> Listed(0, id, work = work, addedAt = book.addedAt) } +
                others.map { Listed(0, id, other = database.others().remember(it.other()), addedAt = it.addedAt) }
            database.lists().put(all.filter { here.add(it.work to it.other) })
        }

        /** One that the reader has gone through takes the place of the same one here that they haven't. */
        override suspend fun import(import: CopiedImport) {
            val all = rows.imports().filter { it.format == import.format }
            // There is only one of what the reader said of single books.
            val said = all.find { it.format == Import.Said }
            if (said == null) all.find { it.at == import.at }?.let { here ->
                if (here.done || !import.done) return
                database.imports().delete(here.id)
            }
            val id = said?.id
                ?: database.imports().start(Import(0, import.format, import.from, import.at, import.done))
            val known = said?.let { rows.past(it.id) }.orEmpty().map { it.same }.toSet()
            import.books.filter { it.of(0, null, null).same !in known }.chunked(AtOnce).forEach { books ->
                val names = books.flatMap { listOfNotNull(it.yours, it.given) }.distinct()
                val works = names.zip(worksOf(names)).toMap()
                val past = books.map { it.of(id, works[it.yours], works[it.given]) }
                database.imports().put(past)
                database.pastBooks().addSittings(books.zip(past).flatMap { (book, row) -> book.sittingsOf(row) })
            }
            import.notes.chunked(AtOnce).forEach { notes -> database.pastBooks().addNotes(notes.map { it.of(id) }) }
        }

        /** Older copies have genres in the codes of files. */
        override suspend fun tastes(tastes: List<CopiedTaste>) =
            rows.addTastes(tastes.flatMap { Taste(0, it.kind, it.name, it.liked).readable() })

        override suspend fun hidden(hidden: List<CopiedHidden>) =
            rows.addHidden(hidden.map { Hidden(it.kind, it.key, it.at) })

        /**
         * Only kinds this app has, and only what it could have written itself: a source's id is also the name of the
         * file with its password. The reader signs in again: the first check says so.
         */
        override suspend fun sources(sources: List<CopiedSource>) {
            val here = rows.connected()
            val kinds = this@Restore.sources.kinds.map { it.id }
            sources.filter { it.kind in kinds && Id.matches(it.id) }
                .filter { it.address == null || it.address.withoutKeys() != null }
                .filterNot { new -> here.any { it.id == new.id || it.isSameServer(new) } }
                .forEach { database.connections().put(it.connected()) }
        }

        override suspend fun settings(settings: List<CopiedSetting>) =
            rows.addSettings(settings.map { Setting(it.name, it.value) })

        /** Marked as another phone's: the sharing joins it with what this one agreed on. */
        override suspend fun shared(shared: List<CopiedShared>) =
            shared.forEach { database.shared().put(Shared(it.server, Shared.copied(it.what), it.value)) }
    }

    private companion object {
        const val AtOnce = 200
        val Id = Regex("[A-Za-z0-9-]+")
    }
}

/** Those that are later than the one [here] with the same key, or that have none. */
private fun <T, K> List<T>.newest(key: (T) -> K, here: Map<K, T>, time: (T) -> Long): List<T> =
    groupBy(key).values.map { same -> same.maxBy(time) }
        .filter { new -> here[key(new)]?.let { time(it) < time(new) } ?: true }

/** Never when the reader left it as it was made: a history without days makes it when it is brought. */
private val Mark.touchedAt: Long get() = if (changedAt == madeAt) 0 else changedAt

/** What was done last counts, and what only one of the two knows is kept. */
internal fun Reading.joinedWith(other: Reading): Reading {
    val (new, old) = if (other.lastAt > lastAt) other to this else this to other
    val finished = if (new.finishedAt != null) new else old
    return new.copy(
        startedAt = listOfNotNull(new.startedAt, old.startedAt).minOrNull(),
        openedAt = new.openedAt ?: old.openedAt,
        finishedAt = finished.finishedAt,
        finishedOffset = finished.finishedOffset,
        stars = new.stars ?: old.stars,
        narratorStars = new.narratorStars ?: old.narratorStars,
        notMyTaste = new.notMyTaste || old.notMyTaste,
        twoPages = new.twoPages ?: old.twoPages
    )
}

private val Reading.lastAt: Long get() = listOfNotNull(startedAt, openedAt, finishedAt).maxOrNull() ?: 0

private fun Connected.isSameServer(other: CopiedSource) = kind == other.kind && user == other.user &&
    address?.withoutKeys()?.trimEnd('/') == other.address?.withoutKeys()?.trimEnd('/')

private fun CopiedListed.other() = checkNotNull(elsewhere).let {
    Other(0, it.key, book.title, book.author, book.series, book.number, book.language, it.cover, it.free)
}
