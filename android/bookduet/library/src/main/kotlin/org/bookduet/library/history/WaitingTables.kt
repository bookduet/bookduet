package org.bookduet.library.history

import java.io.File
import java.time.Clock
import kotlinx.coroutines.flow.first
import org.bookduet.store.Import
import org.bookduet.store.Imports
import org.bookduet.store.PastBooks

/** Tables that wait on the phone, one at most, until the reader has said which column is what. */
internal class WaitingTables(
    private val formats: Set<HistoryFormat>,
    private val imports: Imports,
    private val books: PastBooks,
    private val folder: File,
    private val clock: Clock
) {
    /** Keeps [file], and says the number of the import it will become. */
    suspend fun keep(file: HistoryFile): Long {
        val format = formats.firstOrNull { it.table != null } ?: throw HistoryProblem.NotAHistory()
        readSafely { format.table?.look(file) } ?: throw HistoryProblem.NotAHistory()
        imports.all().first().filter { fileOf(it.id).exists() }.forEach {
            forget(it.id)
            imports.delete(it.id)
        }
        val import = imports.start(Import(format = format.id, from = file.name, at = clock.millis()))
        readSafely {
            file.open().use { from ->
                fileOf(import).outputStream().use { val _ = Budget(Largest).over(from).copyTo(it) }
            }
        }
        return import
    }

    suspend fun of(import: Long): Pair<HistoryFile, HistoryFormat>? {
        val kept = fileOf(import).takeIf { it.exists() } ?: return null
        val name = books.brought(import).first()?.from ?: return null
        return formats.firstOrNull { it.table != null }?.let { HistoryFile(name) { kept.inputStream() } to it }
    }

    fun forget(import: Long) = fileOf(import).delete()

    private fun fileOf(import: Long) = folder.apply { mkdirs() }.resolve("$import")

    private companion object {
        const val Largest = 200L shl 20
    }
}
