package org.bookduet.source.phone

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.io.File

/** A file or a folder as Android's document providers list it. */
internal data class Doc(
    /** The same whichever folder it is found through. */
    val key: String,
    val address: String,
    val name: String,
    val isFolder: Boolean,
    val bytes: Long,
    val changedAt: Long
)

/**
 * One question for each folder. Asking about each file by itself takes a hundred times as long. A folder of the app's
 * own, for files the reader brought one by one, has a `file:` address.
 */
internal class Documents(private val resolver: ContentResolver) {

    /** The folder the reader picked. Null when Android can't show it now. */
    fun root(tree: String): Doc? {
        val uri = Uri.parse(tree)
        uri.ownFile()?.let { return it.takeIf(File::exists)?.toDoc() }
        val id = DocumentsContract.getTreeDocumentId(uri)
        return ask(uri, DocumentsContract.buildDocumentUriUsingTree(uri, id))?.singleOrNull()
    }

    /** What is in [folder]. Null when Android can't show it now. */
    fun inside(folder: Doc): List<Doc>? {
        val uri = Uri.parse(folder.address)
        uri.ownFile()?.let { return it.listFiles()?.map(File::toDoc)?.filterNot { file -> file.name.startsWith('.') } }
        return ask(uri, DocumentsContract.buildChildDocumentsUriUsingTree(uri, DocumentsContract.getDocumentId(uri)))
            ?.filterNot { it.name.startsWith('.') }
    }

    @Suppress("MagicNumber") // The places of [Columns].
    private fun ask(tree: Uri, question: Uri): List<Doc>? = try {
        resolver.query(question, Columns, null, null)?.use { rows ->
            generateSequence { rows.takeIf { it.moveToNext() } }.map {
                val id = it.getString(0)
                Doc(
                    key = "${tree.authority}/$id",
                    address = DocumentsContract.buildDocumentUriUsingTree(tree, id).toString(),
                    name = it.getString(1).orEmpty(),
                    isFolder = it.getString(2) == Document.MIME_TYPE_DIR,
                    bytes = it.getLong(3),
                    changedAt = it.getLong(4)
                )
            }.toList()
        }
    } catch (_: SecurityException) {
        // The reader took it back in Android's settings.
        null
    } catch (_: IllegalArgumentException) {
        // The card it was on is out. Some providers say it with a FileNotFoundException inside.
        null
    } catch (_: IllegalStateException) {
        null
    }

    private companion object {
        val Columns = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE,
            Document.COLUMN_LAST_MODIFIED
        )
    }
}

/** The file at a `file:` address. */
internal fun Uri.ownFile(): File? = path?.takeIf { scheme == ContentResolver.SCHEME_FILE }?.let(::File)

private fun File.toDoc() =
    Doc("file:$name", Uri.fromFile(this).toString(), name, isDirectory, if (isFile) length() else 0, lastModified())
