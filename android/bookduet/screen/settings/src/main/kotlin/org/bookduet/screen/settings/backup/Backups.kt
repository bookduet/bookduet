package org.bookduet.screen.settings.backup

import android.content.Context
import android.net.Uri
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.time.Clock
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import org.bookduet.library.Choice
import org.bookduet.library.Choices
import org.bookduet.library.Settings
import org.bookduet.library.choice
import org.bookduet.nav.Outside
import org.bookduet.nav.PickedFile
import org.bookduet.server.ServerCopy

/** A copy the reader chose to bring back, looked through and waiting for their word. */
data class Chosen(val seen: CopySeen, internal val open: () -> InputStream)

/** Copies of what the reader made: to a file and to their server, and back. */
@SingleIn(AppScope::class)
@Inject
class Backups(
    private val context: Context,
    private val writer: CopyWriter,
    private val reader: CopyReader,
    private val restore: Restore,
    private val server: ServerCopy,
    private val settings: Settings,
    private val clock: Clock
) {
    /** When the last copy was made, wherever it went. 0 for never. */
    val last: Flow<Long> = settings.of(LastAt)

    /** False when the reader changed their mind. */
    suspend fun saveTo(outside: Outside): Boolean {
        val name = "BookDuet ${LocalDate.now(clock)}.zip"
        return outside.save(name, Zip) { writer.write(it) }.also { if (it) done() }
    }

    /** Null when the reader chose none. Throws a [CopyProblem]. */
    suspend fun choose(outside: Outside): Chosen? {
        val file = outside.file(Zip, "application/octet-stream") ?: return null
        val open = { open(file) }
        return Chosen(look(open), open)
    }

    /** Null when there is no server, or no copy on it. */
    suspend fun onServer(): Chosen? {
        val (_, bytes) = server.kept() ?: return null
        return try {
            Chosen(look(bytes::inputStream), bytes::inputStream)
        } catch (_: CopyProblem) {
            null
        }
    }

    /** Joins [chosen] with what is here, to the end even when the screen is left. */
    suspend fun bringBack(chosen: Chosen): CopySeen = withContext(Dispatchers.IO + NonCancellable) {
        chosen.open().use { restore.from(it) }
    }

    /** The night's copy. It goes through a file, as a large one doesn't fit in memory twice. */
    suspend fun keepOnServer(): Boolean = withContext(Dispatchers.IO) {
        val file = File(context.cacheDir, "copy-${UUID.randomUUID()}.zip")
        try {
            file.outputStream().use { writer.write(it) }
            server.keep(clock.millis(), file::inputStream).also { if (it) done() }
        } finally {
            file.delete()
        }
    }

    private suspend fun done() = settings.set(LastAt, clock.millis())

    private suspend fun look(open: () -> InputStream): CopySeen = withContext(Dispatchers.IO) {
        try {
            open().use { reader.look(it) }
        } catch (_: IOException) {
            throw CopyProblem.Damaged()
        }
    }

    private fun open(file: PickedFile): InputStream =
        context.contentResolver.openInputStream(Uri.parse(file.address)) ?: throw IOException("Nothing to read")

    companion object {
        /** Whether a copy goes to the reader's own server every night, when they have one. */
        val OnServer = choice("${Choices.OnThisPhone}copy.server", true)
        val LastAt = Choice("${Choices.OnThisPhone}copy.at", 0L, Long::toString, String::toLongOrNull)
        private const val Zip = "application/zip"
    }
}
