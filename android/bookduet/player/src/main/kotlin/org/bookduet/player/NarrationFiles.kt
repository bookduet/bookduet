package org.bookduet.player

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.io.File
import java.io.IOException
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.ByteString.Companion.encodeUtf8
import org.bookduet.sources.Narration
import org.bookduet.sources.Opened
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.Sources

/** What a voice of the server [source] reads of the book it calls [key]. */
internal data class Narrating(val source: String, val key: String, val voice: String)

/** The chapters a server's voice has read, on the phone or on the server. */
@SingleIn(AppScope::class)
@Inject
@Suppress("TooManyFunctions") // Short ones, for the files and for the marks of what is asked for.
internal class NarrationFiles(
    context: Context,
    private val sources: Sources,
    private val http: OkHttpClient
) {
    private val all = File(context.filesDir, "narration")

    suspend fun narration(source: String): Narration =
        sources.source(source)?.narration ?: throw SourceProblem.NotFound()

    /** The chapter from the phone, else from the server, which makes it first. [onMade] hears how far that is. */
    suspend fun open(reading: Narrating, chapter: Int, onMade: (Double) -> Unit): Opened {
        if (isSaved(reading, chapter)) return Opened.Here(file(reading, chapter).path)
        val narration = narration(reading.source)
        narration.make(reading.key, reading.voice, chapter).collect { onMade(it) }
        return narration.open(reading.key, reading.voice, chapter)
    }

    suspend fun save(reading: Narrating, chapter: Int, onMade: (Double) -> Unit) = withContext(Dispatchers.IO) {
        val to = file(reading, chapter)
        val from = open(reading, chapter, onMade)
        val half = File("${to.path}.half")
        to.parentFile?.mkdirs()
        when (from) {
            is Opened.Here -> if (from.address != to.path) File(from.address).copyTo(half, overwrite = true)
            is Opened.There -> fetch(from, half)
            is Opened.Parts -> error("A chapter in parts")
        }
        if (half.exists() && !half.renameTo(to)) throw IOException("Can't keep a chapter")
        asked(reading, chapter).delete()
        Unit
    }

    private suspend fun fetch(from: Opened.There, to: File) =
        http.newCall(Request.Builder().url(from.address).headers(from.headers).build()).execute().use { answer ->
            if (!answer.isSuccessful) throw IOException("Answered ${answer.code}")
            to.outputStream().use { output ->
                val input = answer.body.byteStream()
                val buffer = ByteArray(Buffer)
                while (true) {
                    coroutineContext.ensureActive()
                    val read = input.read(buffer).takeIf { it >= 0 } ?: break
                    output.write(buffer, 0, read)
                }
            }
        }

    fun isSaved(reading: Narrating, chapter: Int) = file(reading, chapter).exists()

    /** Remembers that [chapter] is wanted, so that it is still brought after the app was closed. */
    fun ask(reading: Narrating, chapter: Int) {
        folder(reading).mkdirs()
        asked(reading, chapter).createNewFile()
    }

    fun forget(reading: Narrating, chapter: Int) {
        asked(reading, chapter).delete()
    }

    fun asked(reading: Narrating): Set<Int> = folder(reading).list().orEmpty().filter { it.endsWith(Asked) }
        .map { it.removeSuffix(Asked).toInt() }.toSortedSet()

    fun remove(reading: Narrating) {
        folder(reading).deleteRecursively()
    }

    private fun asked(reading: Narrating, chapter: Int) = folder(reading).resolve("$chapter$Asked")

    private fun file(reading: Narrating, chapter: Int) = folder(reading).resolve("$chapter")

    /** Named by a digest: what a server calls a voice or a book needn't be a name of a file. */
    private fun folder(reading: Narrating) =
        all.resolve(listOf(reading.source, reading.key, reading.voice).joinToString("\n").encodeUtf8().sha256().hex())

    private companion object {
        const val Asked = ".asked"
        const val Buffer = 64 * 1024
    }
}
