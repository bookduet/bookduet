package org.bookduet.player.text

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.bookduet.file.BookFiles
import org.bookduet.file.CantOpen
import org.bookduet.file.Opener
import org.bookduet.file.PicturePages
import org.bookduet.file.WholeFile
import org.bookduet.file.Why
import org.bookduet.file.tellsWordsOfPdf
import org.bookduet.library.WhySilent
import org.bookduet.player.text.kindle.readKindle
import org.bookduet.sources.Opened
import org.bookduet.sources.Saver
import org.bookduet.sources.SourceProblem
import org.bookduet.store.Copy

/** The copy has nothing that a voice could read. */
internal class NoWords(val why: WhySilent) : Exception(why.name)

/** Reads the text of a copy, wherever it is, and knows which ones have none. */
@Inject
@SingleIn(AppScope::class)
internal class Texts(private val opener: Opener, private val saver: Saver) {
    /** What the files themselves have told, by copy, where it was and how long. */
    private val looked = ConcurrentHashMap<Triple<Long, String?, Long?>, Told>()

    private class Told(val why: WhySilent?)

    /** Throws [NoWords] or a [SourceProblem]. */
    suspend fun of(copy: Copy, title: String, language: String?): BookText = opened(copy, title) { files ->
        val spoken = language?.let(::localeOf)
        when (files) {
            is PicturePages -> files.whySilent()?.let { throw NoWords(it) } ?: readPages(files, spoken)
            is WholeFile if files.format == BookFiles.Format.Kindle -> readKindle(files.file, spoken)
            is WholeFile -> files.file.inputStream().buffered().use { Fb2(spoken).read(it) }
            else -> Epub(files, spoken).read()
        }.also { if (it.chapters.isEmpty()) throw NoWords(WhySilent.Pictures) }
    }

    /** A comic may be in any format. Of all but an FB2, which isn't made for that, a few words tell. */
    private fun BookFiles.checkWords() {
        val some = when (this) {
            is PicturePages -> whySilent()?.let { throw NoWords(it) } ?: return
            is WholeFile if format == BookFiles.Format.Kindle -> readKindle(file, null, most = 1)
            is WholeFile -> return
            else -> Epub(this, null, most = 1).read()
        }
        if (some.chapters.isEmpty()) throw NoWords(WhySilent.Pictures)
    }

    /**
     * Why no voice can read [copy], or null when one can. For some only the file tells: it is looked into when it is on
     * the phone, or [isHere] because it is open already.
     */
    suspend fun whySilent(copy: Copy, title: String, isHere: Boolean): WhySilent? {
        byName(copy.format)?.let { return it }
        looked[copy.file]?.let { return it.why }
        val isWorthIt = isHere || copy.saved != null && !copy.isLargeElsewhere
        if (copy.format !in Uncertain || !isWorthIt) return null
        return try {
            opened(copy, title) { it.checkWords() }
            looked[copy.file] = Told(null)
            null
        } catch (problem: NoWords) {
            problem.why
        } catch (_: SourceProblem.Broken) {
            WhySilent.Damaged
        } catch (_: SourceProblem) {
            // When it is played the reader hears what is wrong.
            null
        }
    }

    private val Copy.file get() = Triple(id, saved, bytes)

    /** One in another app's folder has to be copied to be opened. */
    private val Copy.isLargeElsewhere get() = saved.orEmpty().startsWith("content:") && (bytes ?: 0) > Large

    private fun byName(format: String): WhySilent? = when (format) {
        "pdf" -> WhySilent.OldAndroid.takeUnless { tellsWordsOfPdf }
        in Readable -> null
        in Comics -> WhySilent.Pictures
        else -> WhySilent.Format
    }

    /** Throws [NoWords], which is remembered, or a [SourceProblem]. */
    private suspend fun <T> opened(copy: Copy, title: String, read: (BookFiles) -> T): T = try {
        withContext(Dispatchers.IO) {
            val here = saver.here(copy) as? Opened.Here ?: throw SourceProblem.Broken("no file")
            opener.open(here.address, title).use(read)
        }
    } catch (problem: CancellationException) {
        throw problem
    } catch (@Suppress("TooGenericExceptionCaught") problem: Exception) {
        val told = asTold(problem)
        if (told is NoWords) looked[copy.file] = Told(told.why)
        throw told
    } catch (problem: OutOfMemoryError) {
        // One book is too large for this phone. The others aren't.
        throw SourceProblem.Broken("too large", problem)
    }

    /** What is odd in a file may come out as any exception: it is damaged, and the app isn't. */
    private fun asTold(problem: Exception): Exception = when (problem) {
        is NoWords, is SourceProblem -> problem
        is CantOpen -> when (problem.why) {
            Why.Gone -> SourceProblem.NotFound()
            Why.Protected -> NoWords(WhySilent.Locked)
            Why.Rar -> NoWords(WhySilent.Pictures)
            Why.Kfx, Why.Unknown -> NoWords(WhySilent.Format)
            else -> SourceProblem.Broken("can't be read", problem)
        }
        else -> SourceProblem.Broken("can't be read", problem)
    }

    private companion object {
        const val Large = 32L * 1024 * 1024

        /** A zip may hold any of the others. */
        val Readable =
            setOf("epub", "kepub", "fb2", "fb2.zip", "fbz", "azw3", "azw", "mobi", "prc", "txt", "pdf", "zip")
        val Comics = setOf("cbz", "cbr", "cb7", "cbt", "cba")

        /** A shop may have locked it, or it may hold nothing but pictures. */
        val Uncertain = Readable - setOf("fb2", "fb2.zip", "fbz", "txt")
    }
}
