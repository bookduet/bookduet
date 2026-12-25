package org.bookduet.source.phone

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import org.bookduet.store.AudioFormats
import org.bookduet.store.FolderFile
import org.bookduet.store.Refused.Why

/** What the reader's page and the player open, by how file names end, and what we call it. */
private val Formats = AudioFormats.minus("audio").associateWith { it } + mapOf(
    "epub" to "epub", "fb2" to "fb2", "fb2.zip" to "fb2", "fbz" to "fb2", "mobi" to "mobi", "prc" to "mobi",
    "azw" to "azw", "azw3" to "azw3", "pdf" to "pdf",
    // Audible's own, always locked.
    "aax" to "aax", "aaxc" to "aax", "aa" to "aax"
)

/** Null for a file that isn't a book by its name. */
internal fun formatOf(name: String): String? = endingOf(name)?.let(Formats::get)

internal fun isZippedFictionBook(name: String) = endingOf(name) in setOf("fb2.zip", "fbz")

private fun endingOf(name: String): String? =
    name.lowercase().let { small -> Formats.keys.filter { small.endsWith(".$it") }.maxByOrNull { it.length } }

/** What it is called without the ending that says what kind of file it is. */
internal fun nameWithoutEnding(name: String) = endingOf(name)?.let { name.dropLast(it.length + 1) } ?: name

/** Opens a file once and takes down what it says of itself. */
internal class Reader(private val context: Context, private val covers: Covers) {

    /** Null when the file can't be read now, which says nothing about the file: it may be in a cloud. */
    fun read(source: String, doc: Doc): FolderFile? = try {
        context.contentResolver.bytesOf(doc.address, context.cacheDir)?.use { said(source, doc, it) }
    } catch (_: IOException) {
        null
    } catch (_: OutOfMemoryError) {
        // Others are read at the same time, and the next time it may fit.
        null
    }

    @Suppress("TooGenericExceptionCaught") // Whatever a broken file does to a parser, the next file is still read.
    private fun said(source: String, doc: Doc, bytes: Bytes): FolderFile? {
        val file = FolderFile(source, doc.key, doc.address, doc.name, doc.bytes, doc.changedAt, "")
        val found = try {
            read(doc.name, bytes)
        } catch (problem: Unreadable) {
            return file.with(Info(problem.title, problem.author)).copy(refused = problem.why).takeIf { bytes.areThere }
        } catch (problem: CancellationException) {
            throw problem
        } catch (_: Exception) {
            return file.with(Info()).copy(refused = Why.Damaged).takeIf { bytes.areThere }
        }
        return file.with(found.info).copy(cover = found.picture?.let { covers.keep(doc, it) })
    }

    @OptIn(UnstableApi::class)
    private fun read(name: String, bytes: Bytes): Found = when (formatOf(name)) {
        "epub" -> readEpub(bytes)
        "fb2" -> if (isZippedFictionBook(
                name
            )
        ) zippedFictionBook(bytes, ::readFictionBook) else readFictionBook(bytes.stream())
        "mobi", "azw", "azw3" -> readKindle(bytes)
        "pdf" -> readPdf(bytes)
        "aax" -> throw Unreadable(Why.ProtectedByAmazon)
        else -> readAudio(bytes)
    }

    private fun FolderFile.with(info: Info) = copy(info = Json.encodeToString(info.cut()))
}

internal val FolderFile.what: Info get() = Json.decodeFromString(info)
