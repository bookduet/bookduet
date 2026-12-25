package org.bookduet.source.phone

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.bookduet.sources.Folders
import org.bookduet.sources.Opened
import org.bookduet.sources.Source
import org.bookduet.sources.SourceProblem
import org.bookduet.store.Books
import org.bookduet.store.Connections
import org.bookduet.store.Copy
import org.bookduet.store.FolderFile
import org.bookduet.store.FolderFiles
import org.bookduet.store.FoundBook
import org.bookduet.store.Refused

/** What the database keeps of this source. */
@Serializable
internal data class Picked(
    val folders: List<Folder> = emptyList(),
    /** Those Android still lets us read, though the reader took them out: they may want them back at once. */
    val left: List<String> = emptyList()
) {
    @Serializable
    data class Folder(val address: String, val name: String)
}

/** The books in folders the reader picked. They are read where they are: nothing is copied, moved or changed. */
internal class PhoneSource(
    private val id: String,
    private val context: Context,
    private val connections: Connections,
    private val folderFiles: FolderFiles,
    private val books: Books
) : Source, Folders {
    private val resolver = context.contentResolver
    private val documents = Documents(resolver)
    private val covers = Covers(context)
    private val changing = Mutex()

    override val folders: Folders get() = this

    override fun books(): Flow<List<FoundBook>> = flow {
        // Never set up: that isn't the same as having no folder.
        val picked = picked().first() ?: throw SourceProblem.NotFound()
        withContext(Dispatchers.IO) { covers.tidy(books, folderFiles) }
        Scan(id, documents, folderFiles, Reader(context, covers), this).through(picked.folders.map { it.address })
    }

    override suspend fun refused(): List<Refused> = folderFiles.refused(id).map { file ->
        Refused(id, file.key, file.name, checkNotNull(file.refused), file.what.title, file.what.author)
    }

    override suspend fun open(copy: Copy): Opened = withContext(Dispatchers.IO) {
        val parts = folderFiles.partsOf(id, copy.key)
        if (parts.size > 1) {
            Opened.Parts(parts.map { Opened.Part(Opened.Here(it.address), it.what.title, it.what.millis) })
        } else {
            val file = folderFiles.of(id, listOf(copy.key)).firstOrNull() ?: throw SourceProblem.NotFound()
            if (isZippedFictionBook(file.name)) return@withContext Opened.Here(context.unzipped(file))
            checkIsThere(file.address)
            Opened.Here(Uri.parse(file.address).ownFile()?.path ?: file.address)
        }
    }

    private fun checkIsThere(address: String) = (resolver.fileAt(address) ?: throw SourceProblem.NotFound()).close()

    private fun picked(): Flow<Picked?> = connections.all().map { all ->
        all.find { it.id == id }?.options?.let { Json.decodeFromString<Picked>(it) }
    }

    override fun all(): Flow<List<Folders.Folder>> = picked().map { picked ->
        picked?.folders.orEmpty().map {
            Folders.Folder(it.address, it.name, documents.root(it.address) != null)
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun add(address: String) = change { it.with(address, documents) }

    override suspend fun remove(address: String) = change { picked ->
        picked.copy(folders = picked.folders.filterNot { it.address == address }, left = picked.left + address)
    }

    /** Gives back to Android what the reader took out before the app was last started. */
    suspend fun giveBack() = change { picked ->
        picked.left.forEach { address ->
            try {
                resolver.releasePersistableUriPermission(Uri.parse(address), Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) {
                // The reader was first, in Android's settings.
            }
        }
        picked.copy(left = emptyList())
    }

    private suspend fun change(how: (Picked) -> Picked) = withContext(Dispatchers.IO) {
        changing.withLock {
            val before = picked().first() ?: return@withContext
            val after = how(before)
            if (after != before) connections.setOptions(id, Json.encodeToString(after))
        }
    }
}

/** The reader's page opens a FictionBook only as it is. */
private fun Context.unzipped(file: FolderFile): String {
    val to = File(cacheDir, "unzipped").apply { mkdirs() }
        .resolve("${file.key.hashCode()}-${file.changedAt}.fb2")
    if (to.exists()) return to.path
    val half = File("${to.path}.part")
    val problem = try {
        val bytes = contentResolver.bytesOf(file.address, cacheDir) ?: throw SourceProblem.NotFound()
        bytes.use { zip -> zippedFictionBook(zip) { from -> half.writtenOrGone { from.copyTo(it) } } }
        half.renameTo(to)
        return to.path
    } catch (broken: IOException) {
        broken
    } catch (broken: Unreadable) {
        broken
    }
    throw SourceProblem.Broken("Can't be unzipped", problem)
}

/** With one more folder, by name as they are shown. */
internal fun Picked.with(address: String, documents: Documents) = Picked(
    folders = (folders.filterNot { it.address == address } + Picked.Folder(address, nameOf(address, documents)))
        .sortedWith(compareBy(Naturally) { it.name }),
    left = left - address
)

private fun nameOf(address: String, documents: Documents) = documents.root(address)?.name?.ifEmpty { null }
    ?: Uri.parse(address).lastPathSegment.orEmpty().substringAfterLast('/')
