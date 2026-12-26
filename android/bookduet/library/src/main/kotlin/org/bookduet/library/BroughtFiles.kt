package org.bookduet.library

import android.content.Context
import android.net.Uri
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.withContext
import org.bookduet.sources.SourceKind
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.Sources
import org.bookduet.store.Books
import org.bookduet.store.Connections

/** What became of a file the reader brought. */
sealed interface Brought {
    data class Book(val work: Long) : Brought

    /** It is a book that can't be opened, and the phone's list of those says why. */
    data class Refused(val source: String, val key: String) : Brought
    data object NoBook : Brought
}

/**
 * Brings one file into the library, such as a book from a shop. The app keeps it in a folder of its own, which is one
 * more folder of those on this phone: from then on it is like every other book there.
 */
@SingleIn(AppScope::class)
@Inject
class BroughtFiles(
    private val context: Context,
    private val sources: Sources,
    private val books: Books,
    private val connections: Connections,
    private val scope: CoroutineScope
) {
    /** [address] is what `ContentResolver` opens, [name] what the file is called. */
    suspend fun bring(address: String, name: String): Brought = withContext(Dispatchers.IO) {
        val file = keep(address, name) ?: return@withContext Brought.NoBook
        look(file) ?: Brought.NoBook.also { file.delete() }
    }

    private fun keep(address: String, name: String): File? = try {
        copy(Uri.parse(address), nameFor(name))
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    }

    /** What our reader of the phone's files makes of [file]. */
    private suspend fun look(file: File): Brought? {
        val source = try {
            sourceWith(Uri.fromFile(file.parentFile).toString())
        } catch (_: SourceProblem) {
            null
        } ?: return null
        // A check that ran already may have passed our folder before the file was there.
        return found(file, source) ?: found(file, source)
    }

    private suspend fun found(file: File, source: String): Brought? {
        val check = scope.async { sources.check(source) }
        // The rest of the reader's folders may take a while longer.
        val copy = merge(
            books.copyAt(Uri.fromFile(file).toString()).filter { it != null },
            flow {
                check.await()
                emit(books.copyAt(Uri.fromFile(file).toString()).first())
            }
        ).first()
        if (copy != null) return Brought.Book(copy.work)
        return connections.refused().first().find { it.source == source && it.name == file.name }
            ?.let { Brought.Refused(source, it.key) }
    }

    /** The source of the phone's folders, with ours among them. */
    private suspend fun sourceWith(folder: String): String? {
        val kind = sources.kinds.find { it.shown.group == SourceKind.Group.Phone } ?: return null
        val phone = sources.connected.first().find { it.kind == kind.id }?.id
            ?: return sources.connect(kind.id, SourceKind.Answers(SourceKind.Way.Password, folder)).id
        sources.source(phone)?.folders?.add(folder)
        return phone
    }

    private fun copy(from: Uri, name: String): File? {
        val into = folder().apply { mkdirs() }
        // It starts with a point, so that a check that runs now doesn't see half a book.
        val half = into.resolve(".$name")
        context.contentResolver.openInputStream(from)?.use { bytes -> half.outputStream().use(bytes::copyTo) }
            ?: return null
        val free = generateSequence(1) { it + 1 }.map { into.resolve(numbered(name, it)) }
            .first { !it.exists() || it.length() == half.length() }
        return free.takeIf { half.renameTo(it) }
    }

    /** Its name is what the reader sees among their folders, in the language the app had then. */
    private fun folder() = context.filesDir.resolve("brought").run {
        listFiles()?.firstOrNull { it.isDirectory } ?: resolve(context.getString(R.string.brought_folder))
    }

    private fun nameFor(name: String) =
        name.substringAfterLast('/').trimStart('.').takeLast(LongestName).ifEmpty { "book" }

    private fun numbered(name: String, number: Int) = if (number == 1) name else "($number) $name"

    private companion object {
        const val LongestName = 120
    }
}
