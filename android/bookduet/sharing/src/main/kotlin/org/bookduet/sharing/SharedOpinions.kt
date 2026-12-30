package org.bookduet.sharing

import dev.zacsweers.metro.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import org.bookduet.library.history.SaidOfOthers
import org.bookduet.server.BookName
import org.bookduet.server.Opinion
import org.bookduet.server.SharedBooks
import org.bookduet.store.Import
import org.bookduet.store.Imports
import org.bookduet.store.Other
import org.bookduet.store.Past
import org.bookduet.store.PastBooks
import org.bookduet.store.Reading
import org.bookduet.store.Readings
import org.bookduet.store.SharedRows
import org.bookduet.store.samenessOf

@Serializable
internal data class AgreedOpinions(
    val said: Map<String, String> = emptyMap(),
    /** The digests of both sides when there was nothing left to tell. */
    val there: String = "",
    val here: String = "",
    /** What the server calls the books of the phone's library. */
    val keys: Map<Long, String> = emptyMap()
)

/** What the opinions of the phone are kept in. */
@Inject
class OpinionRows(
    val shared: SharedRows,
    val readings: Readings,
    val imports: Imports,
    val past: PastBooks,
    val said: SaidOfOthers
)

/**
 * The stars of each book, and which aren't for the reader. The books they picked as liked when they set the app up
 * stay on the phone: the server has only books that were read.
 */
@Inject
class SharedOpinions(private val rows: OpinionRows) {

    /** [digest] tells whether something is new there. */
    internal suspend fun share(digest: String, there: SharedBooks, ledger: Ledger) {
        val old = ledger.of<AgreedOpinions>(Area) ?: AgreedOpinions()
        val asked = here(old)
        if (digest == old.there && signOf(asked) == old.here) return
        val answer = there.opinions(asked.map { it.name })
        val keys = asked.zip(answer.keys).mapNotNull { (one, key) -> key?.let { one.id to it } }.toMap()
        ledger.note(Area, Exchange(old, keys, answer.books, there).run(digest))
    }

    /** One book that the reader thinks something of: of their own when it has a [work], else one they told of. */
    private class Mine(val work: Long?, val past: Past?, val name: BookName, val stars: Int?, val isOut: Boolean) {
        val id = "${work ?: "said ${past?.id}"}"
        val what = listOf(id, name.title, name.author, "$stars", "$isOut")
    }

    /** With the books: the stars of one that has just come are there already. */
    private suspend fun signOf(all: List<Mine>) = digestOf(all.map { it.what } + listOf(listOf(rows.shared.works())))

    private suspend fun here(old: AgreedOpinions): List<Mine> {
        val own = rows.shared.opinions().first().map {
            val name = BookName(it.title, it.author, it.isbn, it.language, old.keys[it.work])
            Mine(it.work, null, name, it.stars, it.notMyTaste)
        }
        val import = rows.imports.all().first().find { it.format == Import.Said } ?: return own
        return own + rows.past.all(import.id).filter { it.stars != null || !it.counts }.map {
            val name = BookName(it.title, it.author, it.isbn, key = it.key)
            Mine(null, it, name, it.stars?.inStars().takeIf { _ -> it.counts }, !it.counts)
        }
    }

    private inner class Exchange(
        private val old: AgreedOpinions,
        private val keys: Map<String, String>,
        books: List<Opinion>,
        private val there: SharedBooks
    ) {
        private val theirs = books.associateBy { it.key }
        private lateinit var mine: Map<String, List<Mine>>
        private lateinit var works: Map<String, Set<Long>>

        suspend fun run(digest: String): AgreedOpinions {
            // Once more: the reader may have changed something while the server was asked.
            val all = here(old)
            mine = all.filter { it.id in keys }.groupBy { keys.getValue(it.id) }
            works = findWorks()
            val merged = Merged(mine.said(), theirs.values.said(), old.said - ofLostBooks())
            val agreed = merged.all.toMutableMap()
            val isTaken = merged.take.map { (what, value) -> take(what, value, agreed) }.any { it }
            if (merged.tell.isNotEmpty()) tell(merged, agreed)
            val isQuiet = !isTaken && merged.tell.isEmpty()
            return AgreedOpinions(
                agreed,
                if (isQuiet) digest else "",
                signOf(all),
                works.filterKeys { "$it$Stars" in agreed || "$it$Out" in agreed || it in mine }
                    .flatMap { (key, works) -> works.map { it to key } }.toMap()
            )
        }

        /** The phone's own books by the server's names: with an opinion, with one before, or called the same. */
        private suspend fun findWorks(): Map<String, Set<Long>> {
            val had = old.keys.keys.chunked(AtOnce).flatMap { rows.readings.ofSome(it) }.map { it.work }
                .groupBy { old.keys.getValue(it) }
            val names = theirs.values.mapNotNull { book ->
                samenessOf(book.title.orEmpty(), book.author.orEmpty())?.let { it to book.key }
            }.toMap()
            val called = names.keys.chunked(AtOnce).flatMap { rows.shared.named(it) }
                .groupBy({ names.getValue(it.same) }, { it.id })
            val told = mine.mapValues { (_, all) -> all.mapNotNull { it.work } }
            return (had.keys + called.keys + told.keys).associateWith { key ->
                (had[key].orEmpty() + called[key].orEmpty() + told[key].orEmpty()).toSet()
            }
        }

        private fun Map<String, List<Mine>>.said() = flatMap { (key, all) ->
            listOfNotNull(
                all.firstNotNullOfOrNull { it.stars }?.let { "$key$Stars" to "$it" },
                if (all.any { it.isOut }) "$key$Out" to Yes else null
            )
        }.toMap()

        private fun Collection<Opinion>.said() = flatMap { book ->
            listOfNotNull(
                book.stars?.let { "${book.key}$Stars" to "${it.inStars()}" },
                if (book.isOut) "${book.key}$Out" to Yes else null
            )
        }.toMap()

        /** What was agreed on books that the phone has no more: that they are gone says nothing of their stars. */
        private fun ofLostBooks(): Set<String> {
            val lost = old.keys.values.toSet() - works.filterValues { it.isNotEmpty() }.keys - mine.keys
            return old.said.keys.filter { it.substringBefore(Of) in lost }.toSet()
        }

        private suspend fun tell(merged: Merged, agreed: MutableMap<String, String>) {
            val told = merged.tell.keys.map { it.substringBefore(Of) }.distinct().map { key ->
                // Half a star that was given there stays.
                val stars =
                    if ("$key$Stars" in merged.tell) merged.all["$key$Stars"]?.toDouble() else theirs[key]?.stars
                Opinion(key, "$key$Out" in merged.all, stars)
            }
            val now = there.keep(told).books
            val said = now.said()
            val known = now.map { it.key }.toSet()
            merged.tell.forEach { (what, value) ->
                when {
                    what.substringBefore(Of) !in known -> agreed -= what
                    // It may be locked there.
                    said[what] != value -> {
                        said[what]?.let { agreed[what] = it } ?: agreed.remove(what)
                        val _ = take(what, said[what], agreed)
                    }
                }
            }
        }

        /** False when the phone has no such book. Should it come, it isn't agreed on yet. */
        private suspend fun take(what: String, value: String?, agreed: MutableMap<String, String>): Boolean {
            val key = what.substringBefore(Of)
            val own = works[key].orEmpty()
            val isPlaced = when {
                what.endsWith(Out) -> {
                    out(key, own, value != null)
                    true
                }
                own.isNotEmpty() -> {
                    change(own) { it.copy(stars = value?.toInt()) }
                    true
                }
                else -> ofOther(key)?.takeIf { said -> rows.said.of(said).first()?.counts == true }
                    ?.let { rows.said.rate(it, value?.toInt()) } != null
            }
            if (!isPlaced) agreed -= what
            return isPlaced
        }

        private suspend fun out(key: String, own: Set<Long>, isOut: Boolean) {
            change(own) { it.copy(notMyTaste = isOut) }
            if (!isOut) {
                mine[key].orEmpty().mapNotNull { it.past }.filter { !it.counts }.forEach { rows.said.bringBack(it) }
            } else if (own.isEmpty()) {
                ofOther(key)?.let { val _ = rows.said.refuse(it) }
            }
        }

        private suspend fun change(works: Set<Long>, how: (Reading) -> Reading) {
            val now = rows.readings.ofSome(works.toList()).associateBy { it.work }
            rows.readings.putAll(works.map { how(now[it] ?: Reading(it)) })
        }

        private fun ofOther(key: String): Other? =
            mine[key].orEmpty().firstNotNullOfOrNull { it.past }
                ?.let { Other(key = key, title = it.title, author = it.author) }
                ?: theirs[key]?.let { Other(key = key, title = it.title ?: return null, author = it.author.orEmpty()) }
    }

    private companion object {
        const val Area = "opinions"
        const val Of = "|"
        const val Stars = "|stars"
        const val Out = "|out"
        const val Yes = "yes"

        /** As many as a question to the database may have. */
        const val AtOnce = 500
        const val Most = 5

        fun Double.inStars() = roundToInt().coerceIn(1, Most)
    }
}
