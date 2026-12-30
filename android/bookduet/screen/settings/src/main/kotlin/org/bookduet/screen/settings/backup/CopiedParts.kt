@file:Suppress("TooManyFunctions") // One for each table.

package org.bookduet.screen.settings.backup

import kotlinx.serialization.Serializable
import org.bookduet.store.BookList
import org.bookduet.store.Connected
import org.bookduet.store.Hidden
import org.bookduet.store.Import
import org.bookduet.store.Listed
import org.bookduet.store.Mark
import org.bookduet.store.MarkKind
import org.bookduet.store.Match
import org.bookduet.store.Named
import org.bookduet.store.Other
import org.bookduet.store.Past
import org.bookduet.store.PastNote
import org.bookduet.store.PastSitting
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.bookduet.store.Reading
import org.bookduet.store.Setting
import org.bookduet.store.Shared
import org.bookduet.store.Sitting
import org.bookduet.store.Taste
import org.bookduet.store.TasteKind
import org.bookduet.store.Work

// What the file of a copy holds: a zip with one JSON file for each kind of thing. Times are in milliseconds since
// 1970. These are apart from the tables, which may change while old files stay readable. A new field needs a value for
// when it is missing; a change that older apps would misread needs a higher Format.

/** The version of the file. An app refuses a higher one than its own. */
internal const val Format = 1

/** `about.json`, first in the file. */
@Serializable
data class CopiedAbout(val app: String = "BookDuet", val version: Int, val madeAt: Long)

/** `end.json`, last in the file: without it, or with other numbers than were read, a part is missing. */
@Serializable
data class CopiedCounts(
    val books: Int = 0,
    val notes: Int = 0,
    val lists: Int = 0,
    val imports: Int = 0,
    val tastes: Int = 0,
    val hidden: Int = 0,
    val sources: Int = 0,
    val settings: Int = 0,
    val shared: Int = 0
)

/** A book by its name, as its number is only one phone's. */
@Serializable
data class CopiedName(
    val title: String,
    val author: String,
    val isbn: String? = null,
    val series: String? = null,
    val number: Double? = null,
    val language: String? = null,
    val year: Int? = null
) {
    fun named() = Named(title, author, isbn, series, number, language, year)
}

/** One of `books.json`: what the reader did with one book. */
@Serializable
data class CopiedBook(
    val book: CopiedName,
    val reading: CopiedReading? = null,
    val places: List<CopiedPlace> = emptyList(),
    val marks: List<CopiedMark> = emptyList(),
    val sittings: List<CopiedSitting> = emptyList()
)

@Serializable
data class CopiedReading(
    val fraction: Double = 0.0,
    val startedAt: Long? = null,
    val openedAt: Long? = null,
    val finishedAt: Long? = null,
    val stars: Int? = null,
    val narratorStars: Int? = null,
    val notMyTaste: Boolean = false,
    val twoPages: Boolean? = null,
    /** As in [CopiedSitting.utcOffset], for [finishedAt]. */
    val finishedOffset: Int = 0
) {
    fun of(work: Long) = Reading(
        work, fraction, startedAt, openedAt, finishedAt, stars, narratorStars, notMyTaste, twoPages, finishedOffset
    )
}

@Serializable
data class CopiedPlace(
    val device: String,
    val kind: PlaceKind,
    val fraction: Double,
    val at: String,
    val page: Int? = null,
    val chapter: String? = null,
    val deviceName: String? = null,
    val seenAt: Long,
    val sent: Boolean = false
) {
    /**
     * The file says nothing of the copy of the book that [at] was a place in, as its number is only one phone's. So
     * this phone's own place comes back without it: [fraction] holds in every copy.
     */
    fun of(work: Long) = Place(
        work, device, kind, fraction, at.takeUnless { device == Place.ThisDevice }.orEmpty(), page, chapter, deviceName,
        seenAt, sent
    )
}

@Serializable
data class CopiedMark(
    val id: String,
    val kind: MarkKind,
    val inAudio: Boolean = false,
    val at: String,
    val fraction: Double,
    val text: String? = null,
    val note: String? = null,
    val colour: Int = 0,
    val chapter: String? = null,
    val page: Int? = null,
    val madeAt: Long,
    val changedAt: Long,
    val deleted: Boolean = false,
    val sent: Boolean = false
) {
    fun of(work: Long) = Mark(
        id, work, kind, inAudio, at, fraction, text, note, colour, chapter, page, madeAt, changedAt, deleted, sent
    )
}

@Serializable
data class CopiedSitting(
    val id: String,
    val kind: PlaceKind,
    val startedAt: Long,
    val endedAt: Long,
    val millis: Long,
    val pages: Int = 0,
    val sent: Boolean = false,
    /** In milliseconds: the day it counts for is the one the reader had there and then. */
    val utcOffset: Int = 0
) {
    fun of(work: Long) = Sitting(id, work, kind, startedAt, endedAt, millis, pages, sent, utcOffset)
}

/** One of `lists.json`. */
@Serializable
data class CopiedList(val name: String, val wanted: Boolean = false, val madeAt: Long, val books: List<CopiedListed>)

@Serializable
data class CopiedListed(val book: CopiedName, val addedAt: Long, val elsewhere: CopiedElsewhere? = null)

/** What there is to know of a listed book that isn't the reader's. */
@Serializable
data class CopiedElsewhere(val key: String, val cover: String? = null, val free: Boolean = false)

/** One of `history.json`. */
@Serializable
data class CopiedImport(
    val format: String,
    val from: String,
    val at: Long,
    val done: Boolean = false,
    val books: List<CopiedPast>,
    val notes: List<CopiedPastNote> = emptyList()
)

/** What was marked in a book of an import, while nobody knows which of the reader's own that is. */
@Serializable
data class CopiedPastNote(
    val id: String,
    val same: String,
    val text: String? = null,
    val note: String? = null,
    val madeAt: Long
) {
    fun of(import: Long) = PastNote(import, id, same, text, note, madeAt)
}

/** When a book of an import was read, as [CopiedSitting] has it for one of the reader's own. */
@Serializable
data class CopiedPastSitting(
    val kind: PlaceKind,
    val startedAt: Long,
    val endedAt: Long,
    val millis: Long,
    val utcOffset: Int = 0
)

@Serializable
data class CopiedPast(
    val title: String,
    val author: String,
    val isbn: String? = null,
    val series: String? = null,
    val genres: String? = null,
    val startedAt: Long? = null,
    val finishedAt: Long? = null,
    /** Also of a book whose day of finishing nobody knows. */
    val finished: Boolean = finishedAt != null,
    val opened: Boolean = false,
    val minutes: Int? = null,
    val stars: Double? = null,
    val forChildren: Boolean = false,
    val counts: Boolean = true,
    val match: Match = Match.None,
    val key: String? = null,
    /** The book whose [CopiedReading] it wrote into, and what. Older copies leave it out when it is [yours]. */
    val gaveTo: CopiedName? = null,
    val gaveStart: Long? = null,
    val gaveFinish: Long? = null,
    val gaveStars: Int? = null,
    val tookFinish: Long? = null,
    /** The reader's own book it is. */
    val yours: CopiedName? = null,
    val sittings: List<CopiedPastSitting> = emptyList()
) {
    val given: CopiedName? get() = gaveTo ?: yours.takeIf { gaveFinish != null || gaveStars != null }

    fun of(import: Long, work: Long?, gaveTo: Long?) = Past(
        0, import, title, author, isbn, series, genres, startedAt, finishedAt, finished, opened, minutes, stars,
        forChildren, counts, match, work, key, gaveTo = gaveTo, gaveStart = gaveStart, gaveFinish = gaveFinish,
        gaveStars = gaveStars, tookFinish = tookFinish
    )

    fun sittingsOf(past: Past) = sittings.map {
        PastSitting(past.import, past.same, it.kind, it.startedAt, it.endedAt, it.millis, it.utcOffset)
    }
}

/** One of `taste.json`. */
@Serializable
data class CopiedTaste(val kind: TasteKind, val name: String, val liked: Boolean)

/** One of `hidden.json`. */
@Serializable
data class CopiedHidden(val kind: String, val key: String, val at: Long)

/** One of `sources.json`. Without the password: the reader signs in again. */
@Serializable
data class CopiedSource(
    val id: String,
    val kind: String,
    val name: String,
    val address: String? = null,
    val user: String? = null,
    val options: String? = null,
    val addedAt: Long
) {
    fun connected() = Connected(id, kind, name, address, user, options, addedAt)
}

/** One of `settings.json`. */
@Serializable
data class CopiedSetting(val name: String, val value: String)

/** One of `shared.json`: what the phone and a server had agreed on, in words that only the sharing itself reads. */
@Serializable
data class CopiedShared(val server: String, val what: String, val value: String)

internal fun Work.copied() = CopiedName(title, author, isbn, series, seriesNumber, language, year)

internal fun Other.copied() = CopiedName(title, author, null, series, seriesNumber, language)

internal fun Reading.copied() = CopiedReading(
    fraction, startedAt, openedAt, finishedAt, stars, narratorStars, notMyTaste, twoPages, finishedOffset
)

internal fun Place.copied() = CopiedPlace(device, kind, fraction, at, page, chapter, deviceName, seenAt, sent)

internal fun Mark.copied() =
    CopiedMark(id, kind, inAudio, at, fraction, text, note, colour, chapter, page, madeAt, changedAt, deleted, sent)

internal fun Sitting.copied() = CopiedSitting(id, kind, startedAt, endedAt, millis, pages, sent, utcOffset)

internal fun BookList.copied(books: List<CopiedListed>) = CopiedList(name, wanted, madeAt, books)

internal fun Listed.copied(work: Work?, other: Other?): CopiedListed? = when {
    work != null -> CopiedListed(work.copied(), addedAt)
    other != null -> CopiedListed(other.copied(), addedAt, CopiedElsewhere(other.key, other.cover, other.free))
    else -> null
}

internal fun Import.copied(books: List<CopiedPast>, notes: List<PastNote>) =
    CopiedImport(format, from, at, done, books, notes.map { it.copied() })

private fun PastNote.copied() = CopiedPastNote(id, same, text, note, madeAt)

internal fun Past.copied(yours: Work?, to: Work?, sittings: List<PastSitting>) = CopiedPast(
    title, author, isbn, series, genres, startedAt, finishedAt, finished, opened, minutes, stars, forChildren, counts,
    match, key, to?.copied(), gaveStart, gaveFinish, gaveStars, tookFinish, yours?.copied(),
    sittings.map { CopiedPastSitting(it.kind, it.startedAt, it.endedAt, it.millis, it.utcOffset) }
)

internal fun Taste.copied() = CopiedTaste(kind, name, liked)

internal fun Hidden.copied() = CopiedHidden(kind, key, at)

internal fun Setting.copied() = CopiedSetting(name, value)

internal fun Shared.copied() = CopiedShared(server, what, value)
