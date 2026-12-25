package org.bookduet.screen.settings.backup

import androidx.room.withTransaction
import dev.zacsweers.metro.Inject
import java.io.InputStream
import java.time.Clock
import org.bookduet.sources.Sources
import org.bookduet.store.BookList
import org.bookduet.store.Copying
import org.bookduet.store.DuetDatabase
import org.bookduet.store.Hidden
import org.bookduet.store.Import
import org.bookduet.store.Listed
import org.bookduet.store.Other
import org.bookduet.store.Reading
import org.bookduet.store.Setting
import org.bookduet.store.Taste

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

    private inner class Joining : CopyTaker {
        private val rows: Copying = database.copying()

        override suspend fun books(books: List<CopiedBook>) {
            val works = rows.worksOf(books.map { it.book.named() }, clock.millis())
            val both = books.zip(works)
            joinReadings(both, works)
            val places = rows.places(works).associateBy { Triple(it.work, it.device, it.kind) }
            rows.putPlaces(
                both.flatMap { (book, work) -> book.places.map { it.of(work) } }
                    .newest({ Triple(it.work, it.device, it.kind) }, places) { it.seenAt }
            )
            val marks = both.flatMap { (book, work) -> book.marks.map { it.of(work) } }
            val marksHere = rows.marksNamed(marks.map { it.id }).associateBy { it.id }
            rows.putMarks(marks.newest({ it.id }, marksHere) { it.changedAt })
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

        override suspend fun list(list: CopiedList) {
            val id = rows.lists().find { if (list.wanted) it.wanted else !it.wanted && it.name == list.name }?.id
                ?: database.lists().make(BookList(0, list.name, list.wanted, list.madeAt))
            // SQLite takes two empty numbers for different ones, so what is there already is left out here.
            val here = rows.listed(id).map { it.work to it.other }.toMutableSet()
            val (yours, others) = list.books.partition { it.elsewhere == null }
            val works = rows.worksOf(yours.map { it.book.named() }, clock.millis())
            val all = yours.zip(works) { book, work -> Listed(0, id, work = work, addedAt = book.addedAt) } +
                others.map { Listed(0, id, other = database.others().remember(it.other()), addedAt = it.addedAt) }
            database.lists().put(all.filter { here.add(it.work to it.other) })
        }

        override suspend fun import(import: CopiedImport) {
            if (rows.imports().any { it.format == import.format && it.at == import.at }) return
            val id = database.imports().start(Import(0, import.format, import.from, import.at, import.done))
            import.books.chunked(AtOnce).forEach { books ->
                val yours = books.mapNotNull { it.yours }
                val works = yours.zip(rows.worksOf(yours.map { it.named() }, clock.millis())).toMap()
                database.imports().put(books.map { it.of(id, works[it.yours]) })
            }
            import.notes.chunked(AtOnce).forEach { notes -> database.pastBooks().addNotes(notes.map { it.of(id) }) }
        }

        override suspend fun tastes(tastes: List<CopiedTaste>) =
            rows.addTastes(tastes.map { Taste(0, it.kind, it.name, it.liked) })

        override suspend fun hidden(hidden: List<CopiedHidden>) =
            rows.addHidden(hidden.map { Hidden(it.kind, it.key, it.at) })

        /** Only kinds this app has. The reader signs in again: the first check says so. */
        override suspend fun sources(sources: List<CopiedSource>) {
            val here = rows.connected()
            val kinds = this@Restore.sources.kinds.map { it.id }
            sources.filter { it.kind in kinds }.map { it.connected() }.filterNot { new ->
                here.any { it.id == new.id || it.kind == new.kind && it.address == new.address && it.user == new.user }
            }.forEach { database.connections().put(it) }
        }

        override suspend fun settings(settings: List<CopiedSetting>) =
            rows.addSettings(settings.map { Setting(it.name, it.value) })
    }

    private companion object {
        const val AtOnce = 200
    }
}

/** Those that are later than the one [here] with the same key, or that have none. */
private fun <T, K> List<T>.newest(key: (T) -> K, here: Map<K, T>, time: (T) -> Long): List<T> =
    groupBy(key).values.map { same -> same.maxBy(time) }
        .filter { new -> here[key(new)]?.let { time(it) < time(new) } ?: true }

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

private fun CopiedListed.other() = checkNotNull(elsewhere).let {
    Other(0, it.key, book.title, book.author, book.series, book.number, book.language, it.cover, it.free)
}
