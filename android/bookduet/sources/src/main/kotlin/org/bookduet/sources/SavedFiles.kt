package org.bookduet.sources

import android.content.Context
import android.net.Uri
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.io.File
import java.io.IOException
import java.time.Clock
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.bookduet.store.Books
import org.bookduet.store.Copy
import org.bookduet.store.Saving
import org.bookduet.store.SavingState
import org.bookduet.store.Savings

/** Saved books are in the app's own folder: one file for a copy, or a folder for an audiobook in parts. */
@ContributesBinding(AppScope::class)
@SingleIn(AppScope::class)
@Inject
class SavedFiles(
    private val context: Context,
    private val sources: Sources,
    private val books: Books,
    private val savings: Savings,
    private val http: OkHttpClient,
    private val clock: Clock,
    private val scope: CoroutineScope
) : Saver {
    private val running = ConcurrentHashMap<Long, Job>()
    private val turns = Semaphore(AtOnce)

    override suspend fun save(copies: List<Copy>) = copies.filter { it.saved == null }.forEach { copy ->
        savings.put(Saving(copy.id, SavingState.Waiting, of = copy.bytes, askedAt = clock.millis()))
        running.computeIfAbsent(copy.id) {
            scope.launch { turns.withPermit { fetch(copy) } }.apply { invokeOnCompletion { running -= copy.id } }
        }
    }

    override suspend fun stop(copy: Long) {
        running.remove(copy)?.cancel()
        savings.delete(copy)
    }

    override suspend fun remove(copies: List<Copy>) = withContext(Dispatchers.IO) {
        copies.forEach { copy ->
            stop(copy.id)
            // Only what the app put there: a file in the reader's own folder isn't its to delete.
            val file = copy.saved?.takeUnless { it.isElsewhere() }?.let(::File) ?: return@forEach
            if (!file.startsWith(folder())) return@forEach
            file.deleteRecursively()
            books.setSaved(copy.id, null)
        }
    }

    override suspend fun here(copy: Copy): Opened = when (val opened = sources.open(copy)) {
        is Opened.Here -> opened
        is Opened.Parts if opened.parts.all { it.from is Opened.Here } -> opened
        else -> Opened.Here(download(opened, File(context.cacheDir, "books/${copy.id}.${copy.format}")) {}.path)
    }

    private suspend fun fetch(copy: Copy) {
        val asked = savings.all().first().find { it.copy == copy.id } ?: return
        try {
            var said = 0L
            val file = download(sources.open(copy), folder().resolve("${copy.id}.${copy.format}")) { bytes ->
                if (bytes - said >= Step) {
                    said = bytes
                    savings.put(asked.copy(state = SavingState.Running, bytes = bytes))
                }
            }
            books.setSaved(copy.id, file.path)
            savings.delete(copy.id)
        } catch (_: IOException) {
            savings.put(asked.copy(state = SavingState.Failed))
        } catch (_: SourceProblem) {
            savings.put(asked.copy(state = SavingState.Failed))
        }
    }

    /** Puts everything at [to]. A half that is left is never taken for the whole: it has another name until the end. */
    private suspend fun download(from: Opened, to: File, progress: suspend (Long) -> Unit): File =
        withContext(Dispatchers.IO) {
            if (to.exists()) return@withContext to
            val half = File("${to.path}.part")
            half.deleteRecursively()
            to.parentFile?.mkdirs()
            when (from) {
                is Opened.Here -> copy(from, half)
                is Opened.There -> copy(from, half, 0, progress)
                is Opened.Parts -> from.parts.foldIndexed(
                    half.apply { mkdirs() } to 0L
                ) { index, (folder, done), part ->
                    val file = folder.resolve("%04d".format(index))
                    folder to done + when (val one = part.from) {
                        is Opened.There -> copy(one, file, done, progress)
                        is Opened.Here -> copy(one, file)
                        is Opened.Parts -> error("Parts in parts")
                    }
                }
            }
            if (!half.renameTo(to)) throw IOException("Can't keep ${to.name}")
            to
        }

    private fun copy(from: Opened.Here, to: File): Long = try {
        val input = if (from.address.isElsewhere()) {
            context.contentResolver.openInputStream(Uri.parse(from.address)) ?: throw IOException("Nothing there")
        } else {
            File(from.address).inputStream()
        }
        input.use { to.outputStream().use(it::copyTo) }
    } catch (problem: SecurityException) {
        // The reader took the folder back.
        throw IOException(problem)
    }

    private suspend fun copy(from: Opened.There, to: File, before: Long, progress: suspend (Long) -> Unit): Long =
        http.newCall(Request.Builder().url(from.address).headers(from.headers).build()).execute().use { answer ->
            if (!answer.isSuccessful) throw IOException("Answered ${answer.code}")
            val input = answer.body.byteStream()
            to.outputStream().use { output ->
                val buffer = ByteArray(Buffer)
                var done = 0L
                while (true) {
                    kotlin.coroutines.coroutineContext.ensureActive()
                    val read = input.read(buffer).takeIf { it >= 0 } ?: break
                    output.write(buffer, 0, read)
                    done += read
                    progress(before + done)
                }
                done
            }
        }

    private fun folder() = File(context.filesDir, "books")

    private companion object {
        const val AtOnce = 2
        const val Buffer = 64 * 1024

        /** How often the screen hears of it, in bytes. */
        const val Step = 512 * 1024L
    }
}
