package org.bookduet.screen.settings.backup

import dev.zacsweers.metro.Inject
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.DecodeSequenceMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.decodeToSequence

/** What a copy holds, read to its end without putting anything back. */
data class CopySeen(val madeAt: Long, val counts: CopiedCounts)

sealed class CopyProblem(message: String) : Exception(message) {
    /** It isn't one of our files, or not all of it is there. */
    class Damaged : CopyProblem("damaged")

    /** A later BookDuet wrote it, in a way this one doesn't know. */
    class TooNew : CopyProblem("written by a later version")

    /** The file is gone, or there is no room for what it holds. */
    class NotRead : CopyProblem("not read")

    class NotSaved : CopyProblem("not saved")
}

/** Takes the things of a copy, a piece at a time. */
internal interface CopyTaker {
    suspend fun books(books: List<CopiedBook>) = Unit

    suspend fun lists(lists: List<CopiedList>) = Unit

    suspend fun import(import: CopiedImport) = Unit

    suspend fun tastes(tastes: List<CopiedTaste>) = Unit

    suspend fun hidden(hidden: List<CopiedHidden>) = Unit

    suspend fun sources(sources: List<CopiedSource>) = Unit

    suspend fun settings(settings: List<CopiedSetting>) = Unit

    suspend fun shared(shared: List<CopiedShared>) = Unit
}

@OptIn(ExperimentalSerializationApi::class)
@Inject
class CopyReader {
    private val json = Json { ignoreUnknownKeys = true }

    /** Reads all of [from]. Throws a [CopyProblem] when it can't. */
    suspend fun look(from: InputStream): CopySeen = read(from, object : CopyTaker {})

    internal suspend fun read(from: InputStream, taker: CopyTaker): CopySeen = withContext(Dispatchers.IO) {
        try {
            parts(ZipInputStream(from.buffered()), taker)
        } catch (_: IOException) {
            throw CopyProblem.Damaged()
        } catch (_: SerializationException) {
            throw CopyProblem.Damaged()
        } catch (_: IllegalArgumentException) {
            throw CopyProblem.Damaged()
        }
    }

    private suspend fun parts(zip: ZipInputStream, taker: CopyTaker): CopySeen {
        val part = Part(zip)
        val about = about(zip.nextEntry?.name, part)
        var seen = CopiedCounts()
        var end: CopiedCounts? = null
        while (true) {
            val name = zip.nextEntry?.name ?: break
            if (name == "end.json") {
                part.may(MostFacts)
                end = json.decodeFromStream(part)
            } else {
                seen = seen.with(name, part, taker)
            }
        }
        if (end != seen) throw CopyProblem.Damaged()
        return CopySeen(about.madeAt, seen)
    }

    /** The first part tells whether this is a file to go on with. */
    private fun about(name: String?, part: Part): CopiedAbout {
        if (name != "about.json") throw CopyProblem.Damaged()
        part.may(MostFacts)
        return json.decodeFromStream<CopiedAbout>(part).also { if (it.version > Format) throw CopyProblem.TooNew() }
    }

    /** Takes one part, and counts it. A part this version doesn't know is passed over. */
    private suspend fun CopiedCounts.with(name: String, part: Part, taker: CopyTaker) = when (name) {
        "books.json" -> {
            var notes = 0
            val books = part.each<CopiedBook> { books ->
                notes += books.sumOf { book -> book.marks.count { !it.deleted } }
                taker.books(books)
            }
            copy(books = books, notes = notes)
        }
        "lists.json" -> copy(lists = part.each(taker::lists))
        "history.json" -> copy(imports = part.each<CopiedImport> { it.forEach { one -> taker.import(one) } })
        "taste.json" -> copy(tastes = part.each(taker::tastes))
        "hidden.json" -> copy(hidden = part.each(taker::hidden))
        "sources.json" -> copy(sources = part.each(taker::sources))
        "settings.json" -> copy(settings = part.each(taker::settings))
        "shared.json" -> copy(shared = part.each(taker::shared))
        else -> this
    }

    private suspend inline fun <reified T> Part.each(take: suspend (List<T>) -> Unit): Int {
        var count = 0
        may(MostThings)
        json.decodeToSequence<T>(this, DecodeSequenceMode.ARRAY_WRAPPED).chunked(AtOnce).forEach {
            count += it.size
            take(it)
            may(MostThings)
        }
        return count
    }

    /** One file in the zip. A few bytes there can unpack to more than fits in memory: [may] says how much is read. */
    private class Part(zip: ZipInputStream) : FilterInputStream(zip) {
        private var left = 0L

        /** Lets [bytes] more be read. */
        fun may(bytes: Long) {
            left = bytes
        }

        override fun read(): Int = super.read().also { if (it >= 0) count(1) }

        override fun read(into: ByteArray, from: Int, length: Int): Int =
            super.read(into, from, length).also { if (it > 0) count(it) }

        private fun count(bytes: Int) {
            left -= bytes
            if (left < 0) throw CopyProblem.Damaged()
        }

        /** The parser may close what it reads, and the next part is still to come. */
        override fun close() = Unit
    }

    private companion object {
        /** In bytes: the most for the few facts of a copy, and for [AtOnce] of the things in it. */
        const val MostFacts = 64 * 1024L
        const val MostThings = 64 * 1024 * 1024L
        const val AtOnce = 200
    }
}
