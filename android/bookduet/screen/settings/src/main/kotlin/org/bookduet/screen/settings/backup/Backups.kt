package org.bookduet.screen.settings.backup

import android.content.Context
import android.database.SQLException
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.bookduet.library.Choice
import org.bookduet.library.Choices
import org.bookduet.library.Settings
import org.bookduet.library.choice
import org.bookduet.nav.Outside
import org.bookduet.nav.PickedFile
import org.bookduet.server.Kept
import org.bookduet.server.ServerCopy

/** A copy the reader chose to bring back, looked through and waiting for their word. */
data class Chosen(val seen: CopySeen, internal val onServer: Long? = null, internal val open: () -> InputStream)

/** The copy on the reader's server, by when it was kept there. [chosen] is null when it can't be brought back. */
data class ServersCopy(val at: Long, val chosen: Chosen?, val tooNew: Boolean)

/** What became of the night's copy. */
enum class Sent {
    Done,

    /** The server didn't answer, or didn't take it: worth another try. */
    Later,

    /** The one that is there comes from another phone. It is the reader's to say whether it may go. */
    Asks
}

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

    /**
     * When the copies on the server were kept there that this phone may replace: it sent them itself, or has brought
     * them back. Two, because one doesn't always hear whether the last one arrived.
     */
    val ours: Flow<Set<Long>> = settings.of(Ours)

    /** False when the reader changed their mind. Throws a [CopyProblem]. */
    suspend fun saveTo(outside: Outside): Boolean {
        val name = "BookDuet ${LocalDate.now(clock)}.zip"
        return orElse(CopyProblem::NotSaved) { outside.save(name, Zip) { writer.write(it) } }.also { if (it) done() }
    }

    /** Null when the reader chose none. Throws a [CopyProblem]. */
    suspend fun choose(outside: Outside): Chosen? {
        val file = outside.file(Zip, "application/octet-stream") ?: return null
        val open = { open(file) }
        return Chosen(look(open), open = open)
    }

    /** Null when there is no server, or no copy on it. */
    suspend fun onServer(): ServersCopy? {
        val copy = server.kept() as? Kept.Copy ?: return null
        val open = { copy.bytes.inputStream() }
        return try {
            ServersCopy(copy.at, Chosen(look(open), copy.at, open), tooNew = false)
        } catch (_: CopyProblem.TooNew) {
            ServersCopy(copy.at, null, tooNew = true)
        } catch (_: CopyProblem) {
            ServersCopy(copy.at, null, tooNew = false)
        }
    }

    /** Joins [chosen] with what is here, to the end even when the screen is left. Throws a [CopyProblem]. */
    suspend fun bringBack(chosen: Chosen): CopySeen = withContext(Dispatchers.IO + NonCancellable) {
        orElse(CopyProblem::NotRead) { chosen.open().use { restore.from(it) } }
            .also { chosen.onServer?.let { settings.set(Ours, setOf(it)) } }
    }

    /**
     * The night's copy. It goes through a file, as a large one doesn't fit in memory twice. The server keeps one copy:
     * [replacing] lets this one take the place of another phone's.
     */
    suspend fun keepOnServer(replacing: Boolean = false): Sent = withContext(Dispatchers.IO) {
        val there = server.kept() ?: return@withContext Sent.Later
        val before = (there as? Kept.Copy)?.at
        val theirs = before?.takeIf { it !in ours.first() }
        if (theirs != null && !replacing) return@withContext Sent.Asks
        val file = File(context.cacheDir, "copy-${UUID.randomUUID()}.zip")
        try {
            file.outputStream().use { writer.write(it) }
            val at = clock.millis()
            // Another phone's stays theirs until this one is there, or the next night would take its place unasked.
            settings.set(Ours, setOfNotNull(before.takeIf { theirs == null }, at))
            val kept = server.keep(at, replacing = theirs != null, file::inputStream)
            if (kept) Sent.Done.also { sent() } else Sent.Later
        } catch (_: IOException) {
            Sent.Later
        } finally {
            file.delete()
        }
    }

    private suspend fun sent() {
        settings.set(Asked, false)
        done()
    }

    private suspend fun done() = settings.set(LastAt, clock.millis())

    private suspend fun look(open: () -> InputStream): CopySeen =
        withContext(Dispatchers.IO) { orElse(CopyProblem::NotRead) { open().use { reader.look(it) } } }

    private fun open(file: PickedFile): InputStream =
        context.contentResolver.openInputStream(Uri.parse(file.address)) ?: throw IOException("Nothing to read")

    /** A full disk, a file that is gone and one the reader may not open are all told of as [problem]. */
    private inline fun <T> orElse(problem: () -> CopyProblem, what: () -> T): T = try {
        what()
    } catch (_: IOException) {
        throw problem()
    } catch (_: SecurityException) {
        throw problem()
    } catch (_: SQLException) {
        throw problem()
    }

    companion object {
        /** Whether a copy goes to the reader's own server every night, when they have one. */
        val OnServer = choice("${Choices.OnThisPhone}copy.server", true)

        /** Whether the reader was told that the server's copy waits for their word. */
        val Asked = choice("${Choices.OnThisPhone}copy.asked", false)
        val LastAt = Choice("${Choices.OnThisPhone}copy.at", 0L, Long::toString, String::toLongOrNull)
        val Ours = Choice(
            "${Choices.OnThisPhone}copy.ours",
            emptySet<Long>(),
            { it.joinToString(",") },
            { text -> text.split(',').mapNotNull(String::toLongOrNull).toSet() }
        )
        private const val Zip = "application/zip"
    }
}
