package org.bookduet.screen.reader.words

import android.content.Context
import androidx.core.net.toUri
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import org.bookduet.library.Undo
import org.bookduet.nav.PickedFile

/** A dictionary on the phone. [from] and [to] are languages, unknown for one from the reader's own file. */
data class Dictionary(
    val id: String,
    val name: String?,
    val from: String?,
    val to: String?,
    val bytes: Long,
    val about: String
)

/** The dictionaries on the phone, and fetching more. What is on the phone needs no network and tells nobody. */
@SingleIn(AppScope::class)
@Inject
class Dictionaries(private val context: Context, private val http: OkHttpClient) {
    private val folder = File(context.filesDir, "dictionaries").apply { clear() }
    private val here = MutableStateFlow(found())
    private val coming = MutableStateFlow(emptyMap<String, Double>())
    private val open = mutableMapOf<String, StarDict>()

    val onPhone: StateFlow<List<Dictionary>> = here

    /** How far each one is that is being fetched, by [Offered.id]. */
    val fetching: StateFlow<Map<String, Double>> = coming

    /** False when it didn't come. */
    suspend fun get(wanted: Offered): Boolean = withContext(Dispatchers.IO) {
        if (wanted.id in coming.value) return@withContext true
        coming.update { it + (wanted.id to 0.0) }
        try {
            http.newCall(Request.Builder().url(wanted.address).build()).execute().use { answer ->
                if (!answer.isSuccessful) throw IOException("Answered ${answer.code}")
                val body = Counted(answer.body.byteStream()) { read ->
                    coroutineContext.ensureActive()
                    coming.update { it + (wanted.id to (read.toDouble() / wanted.bytes).coerceAtMost(1.0)) }
                }
                unpack(body, wanted.id, Label(null, wanted.from, wanted.to))
            }
        } catch (_: IOException) {
            false
        } finally {
            coming.update { it - wanted.id }
        }
    }

    /** False when [picked] is no StarDict dictionary in a zip. */
    suspend fun add(picked: PickedFile): Boolean = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.openInputStream(picked.address.toUri())?.use {
                unpack(it, UUID.randomUUID().toString(), Label(picked.name.substringBeforeLast('.'), null, null))
            } ?: false
        } catch (_: IOException) {
            false
        }
    }

    /** It is only put aside until the app starts again, so that it can come back. */
    suspend fun remove(dictionary: Dictionary): Undo {
        val from = folder.resolve(dictionary.id)
        val aside = folder.resolve(dictionary.id + Aside)
        withContext(Dispatchers.IO) {
            synchronized(open) { open.remove(dictionary.id)?.close() }
            aside.deleteRecursively()
            from.renameTo(aside)
            here.value = found()
        }
        return Undo {
            withContext(Dispatchers.IO) {
                aside.renameTo(from)
                here.value = found()
            }
        }
    }

    internal fun open(dictionary: Dictionary): StarDict =
        synchronized(open) { open.getOrPut(dictionary.id) { StarDict(folder.resolve(dictionary.id)) } }

    /** Takes only the files of a dictionary out of the zip, whatever they are called in it. */
    private fun unpack(from: InputStream, id: String, label: Label): Boolean {
        val half = folder.resolve(id + Half).apply {
            deleteRecursively()
            mkdirs()
        }
        val zip = ZipInputStream(from)
        generateSequence { zip.nextEntry }.forEach { entry ->
            val ending = Endings.find { entry.name.endsWith(it) } ?: return@forEach
            val packed = ending.endsWith(".gz")
            half.resolve("dictionary${ending.removeSuffix(".gz")}").outputStream().use { to ->
                (if (packed) GZIPInputStream(zip) else zip).copyTo(to)
            }
        }
        val whole = try {
            StarDict(half).use { true }
        } catch (_: IOException) {
            false
        }
        if (!whole) {
            half.deleteRecursively()
            return false
        }
        half.resolve(LabelFile).writeText(Json.encodeToString(label))
        folder.resolve(id).deleteRecursively()
        return half.renameTo(folder.resolve(id)).also { here.value = found() }
    }

    /** What was removed for good the last time, or came only in part. */
    private fun File.clear() = listFiles().orEmpty()
        .filter { it.name.endsWith(Half) || it.name.endsWith(Aside) }.forEach { it.deleteRecursively() }

    private fun found(): List<Dictionary> = folder.listFiles().orEmpty()
        .filter { it.isDirectory && !it.name.endsWith(Half) && !it.name.endsWith(Aside) }
        .mapNotNull(::describe)
        .sortedBy { it.id }

    private fun describe(from: File): Dictionary? = try {
        val label = Json.decodeFromString<Label>(from.resolve(LabelFile).readText())
        val about = StarDict(from).use { it.description }
        Dictionary(from.name, label.name, label.from, label.to, from.listFiles().orEmpty().sumOf(File::length), about)
    } catch (_: IOException) {
        null
    } catch (_: SerializationException) {
        null
    }

    @Serializable
    private data class Label(val name: String?, val from: String?, val to: String?)

    private companion object {
        const val Half = ".part"
        const val Aside = ".removed"
        const val LabelFile = "label.json"
        val Endings = listOf(".ifo", ".idx", ".idx.gz", ".syn", ".syn.gz", ".dict", ".dict.dz")
    }
}

/** Says now and then how much was read. */
private class Counted(from: InputStream, private val said: (Long) -> Unit) : java.io.FilterInputStream(from) {
    private var read = 0L
    private var told = 0L

    override fun read(): Int = super.read().also { if (it >= 0) count(1) }

    override fun read(to: ByteArray, at: Int, length: Int): Int = super.read(to, at, length).also { count(it) }

    private fun count(more: Int) {
        read += more.coerceAtLeast(0)
        if (read - told < Step) return
        told = read
        said(read)
    }

    private companion object {
        const val Step = 256 * 1024
    }
}
