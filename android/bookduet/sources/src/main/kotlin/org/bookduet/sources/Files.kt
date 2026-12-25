package org.bookduet.sources

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/** Brings files to the phone. One that broke off is gone on with, and no file is fetched twice at once. */
internal class Files(private val context: Context, private val http: OkHttpClient) {
    private val busy = ConcurrentHashMap<File, Mutex>()

    /** Puts everything at [to]. A half that is left is never taken for the whole: it has another name until the end. */
    suspend fun fetch(from: Opened, to: File, progress: suspend (Long) -> Unit = {}): File =
        busy.getOrPut(to) { Mutex() }.withLock {
            withContext(Dispatchers.IO) {
                if (to.exists()) return@withContext to
                to.parentFile?.mkdirs()
                val half = File(to.path + Half)
                when (from) {
                    is Opened.Here -> copy(from, half)
                    is Opened.There -> copy(from, half, progress)
                    is Opened.Parts -> {
                        var done = 0L
                        from.parts.forEachIndexed { index, part ->
                            val before = done
                            val file = half.resolve("%04d".format(index))
                            done += fetch(part.from, file) { progress(before + it) }.length()
                        }
                    }
                }
                if (!half.renameTo(to)) throw IOException("Can't keep it")
                to
            }
        }

    @Suppress("ThrowsCount") // One for each way Android says it.
    private fun copy(from: Opened.Here, to: File): Unit = try {
        val input = if (from.address.isElsewhere()) {
            context.contentResolver.openInputStream(Uri.parse(from.address)) ?: throw SourceProblem.NotFound()
        } else {
            File(from.address).inputStream()
        }
        input.use { to.outputStream().use(it::copyTo) }
        Unit
    } catch (_: FileNotFoundException) {
        throw SourceProblem.NotFound()
    } catch (_: SecurityException) {
        // The reader took the folder back.
        throw SourceProblem.NotFound()
    } catch (_: IllegalArgumentException) {
        // What Android says of a file that was deleted from a folder.
        throw SourceProblem.NotFound()
    }

    /** Goes on from the end of [to] when the server says that the rest is of the same file. */
    private suspend fun copy(from: Opened.There, to: File, progress: suspend (Long) -> Unit) {
        val version = File("${to.path}.version")
        val had = if (version.exists()) to.length() else 0
        val request = Request.Builder().url(from.address).headers(from.headers)
        if (had > 0) request.header("Range", "bytes=$had-").header("If-Range", version.readText())
        http.newCall(request.build()).execute().use { answer ->
            if (answer.code == NothingLeft) {
                if (answer.header("Content-Range") == "bytes */$had") return@use
                // The next try starts anew.
                version.delete()
                throw IOException("Answered ${answer.code}")
            }
            if (!answer.isSuccessful) throw SourceProblem.Broken("Answered ${answer.code}")
            if (answer.code != Partial) {
                to.delete()
                version.delete()
                answer.version()?.let(version::writeText)
            }
            write(answer, to, progress)
        }
        version.delete()
    }

    /** What tells this file from a newer one under the same address. A weak tag can't. */
    private fun Response.version() = header("ETag")?.takeUnless { it.startsWith("W/") } ?: header("Last-Modified")

    private suspend fun write(answer: Response, to: File, progress: suspend (Long) -> Unit) {
        val input = answer.body.byteStream()
        FileOutputStream(to, true).use { output ->
            val buffer = ByteArray(Buffer)
            var done = to.length()
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = input.read(buffer).takeIf { it >= 0 } ?: break
                output.write(buffer, 0, read)
                done += read
                progress(done)
            }
        }
    }

    companion object {
        const val Half = ".part"
        private const val Buffer = 64 * 1024
        private const val Partial = 206
        private const val NothingLeft = 416
    }
}
