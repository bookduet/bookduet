package org.bookduet.testing

import android.content.pm.ProviderInfo
import android.database.MatrixCursor
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsProvider
import java.io.File
import java.io.FileNotFoundException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** The phone's own folders as a test wants them, given to the app the way Android gives them. */
@Suppress("TooManyFunctions") // Android asks for most of them.
class TestFolders : DocumentsProvider() {
    private class Entry(val file: File?, val changedAt: Long)

    private val entries = ConcurrentHashMap<String, Entry>()

    /** How often a file was opened, by its path. */
    val opened = ConcurrentHashMap<String, AtomicInteger>()

    /** Paths that Android refuses to show, as when a card is taken out. */
    val out: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Paths that are listed but don't open now, as in a cloud without a network. */
    val shut: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Puts a file at [path], such as "Books/Poe/raven.epub", with the folders it is in. */
    fun put(path: String, bytes: ByteArray, changedAt: Long = 1_000) {
        folder(path.substringBeforeLast('/'))
        val file = File.createTempFile("document", null, context!!.cacheDir).apply { writeBytes(bytes) }
        entries[path] = Entry(file, changedAt)
    }

    fun folder(path: String) {
        path.split(
            '/'
        ).runningReduce { above, name -> "$above/$name" }.forEach { entries.putIfAbsent(it, Entry(null, 1)) }
    }

    fun delete(path: String) {
        entries.keys.removeIf { it == path || it.startsWith("$path/") }
    }

    /** What Android's folder picker answers when the reader picks [path]. */
    fun picked(path: String): String = DocumentsContract.buildTreeDocumentUri(Info.authority, path).toString()

    override fun onCreate() = true

    override fun queryRoots(projection: Array<out String>?) = MatrixCursor(arrayOf())

    override fun queryDocument(id: String, projection: Array<out String>?) = rowsOf(listOf(id), projection)

    override fun queryChildDocuments(parent: String, projection: Array<out String>?, order: String?) =
        rowsOf(entries.keys.filter { it.startsWith("$parent/") && '/' !in it.removePrefix("$parent/") }, projection)
            .also { entryOf(parent) }

    override fun queryChildDocuments(parent: String, projection: Array<out String>?, how: Bundle?) =
        queryChildDocuments(parent, projection, null as String?)

    /** As Android's own provider: what isn't there is in no folder, and that is an error. */
    override fun isChildDocument(parent: String, id: String): Boolean = try {
        entryOf(parent)
        entryOf(id)
        id == parent || id.startsWith("$parent/")
    } catch (gone: FileNotFoundException) {
        throw IllegalArgumentException("Failed to determine if $id is child of $parent: $gone")
    }

    override fun openDocument(id: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor {
        opened.computeIfAbsent(id) { AtomicInteger() }.incrementAndGet()
        if (id in shut) throw FileNotFoundException(id)
        return ParcelFileDescriptor.open(entryOf(id).file, ParcelFileDescriptor.parseMode(mode))
    }

    private fun entryOf(id: String): Entry {
        if (out.any { id == it || id.startsWith("$it/") }) throw FileNotFoundException(id)
        return entries[id] ?: throw FileNotFoundException(id)
    }

    private fun rowsOf(ids: List<String>, projection: Array<out String>?): MatrixCursor {
        val rows = MatrixCursor(projection ?: emptyArray())
        ids.forEach { id ->
            val entry = entryOf(id)
            val row = rows.newRow()
            row.add(Document.COLUMN_DOCUMENT_ID, id)
            row.add(Document.COLUMN_DISPLAY_NAME, id.substringAfterLast('/'))
            row.add(Document.COLUMN_LAST_MODIFIED, entry.changedAt)
            row.add(Document.COLUMN_SIZE, entry.file?.length())
            val type = if (entry.file == null) Document.MIME_TYPE_DIR else "application/octet-stream"
            row.add(Document.COLUMN_MIME_TYPE, type)
        }
        return rows
    }

    companion object {
        /** As a provider must say of itself in a manifest before Android lets the folder picker use it. */
        val Info = ProviderInfo().apply {
            authority = "org.bookduet.testfolders"
            exported = true
            grantUriPermissions = true
            readPermission = android.Manifest.permission.MANAGE_DOCUMENTS
            writePermission = android.Manifest.permission.MANAGE_DOCUMENTS
        }
    }
}
