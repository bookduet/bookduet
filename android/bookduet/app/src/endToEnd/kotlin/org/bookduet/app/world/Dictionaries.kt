package org.bookduet.app.world

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import mockwebserver3.MockResponse
import okio.Buffer
import org.bookduet.app.World

/** The files of a StarDict dictionary that explains [words], by their endings. */
fun starDict(words: Map<String, String>): Map<String, ByteArray> {
    val texts = ByteArrayOutputStream()
    val index = ByteArrayOutputStream()
    words.toSortedMap().forEach { (word, text) ->
        val bytes = text.toByteArray()
        index.write(word.toByteArray() + 0)
        index.write(number(texts.size()) + number(bytes.size))
        texts.write(bytes)
    }
    val about = "StarDict's dict ifo file\nversion=2.4.2\nbookname=test\nwordcount=${words.size}\n" +
        "idxfilesize=${index.size()}\nsametypesequence=h\ndescription=Made for a test\n"
    return mapOf(".ifo" to about.toByteArray(), ".idx" to index.toByteArray(), ".dict" to texts.toByteArray())
}

@Suppress("MagicNumber") // Four bytes, the highest first.
private fun number(value: Int) = byteArrayOf(
    (value ushr 24).toByte(),
    (value ushr 16).toByte(),
    (value ushr 8).toByte(),
    value.toByte()
)

fun zipOf(files: Map<String, ByteArray>): ByteArray = ByteArrayOutputStream().also { to ->
    ZipOutputStream(to).use { zip ->
        files.forEach { (name, bytes) ->
            zip.putNextEntry(ZipEntry(name))
            zip.write(bytes)
        }
    }
}.toByteArray()

/** Puts a dictionary on the phone as the app keeps it, [megabytes] large. */
fun dictionary(id: String, from: String, to: String, words: Map<String, String>, megabytes: Int = 0) {
    val folder = dictionaries().resolve(id).apply { mkdirs() }
    starDict(words).forEach { (ending, bytes) -> folder.resolve("dictionary$ending").writeBytes(bytes) }
    folder.resolve("label.json").writeText("""{"name":null,"from":"$from","to":"$to"}""")
    // Empty space at the end of the explanations: it is there and takes none.
    val rest = megabytes * Megabyte - folder.listFiles().orEmpty().sumOf(File::length)
    if (rest > 0) RandomAccessFile(folder.resolve("dictionary.dict"), "rw").use { it.setLength(it.length() + rest) }
}

private const val Megabyte = 1_000_000L

/** The app's own folder, which outlives a test. */
fun dictionaries() = File(ApplicationProvider.getApplicationContext<Context>().filesDir, "dictionaries")

/** The two dictionaries of the drawing. */
val TwoDictionaries = World.Part {
    dictionaries().deleteRecursively()
    dictionary("en-en", "en", "en", mapOf("star" to "A light in the sky."), megabytes = 21)
    dictionary("ru-ru", "ru", "ru", mapOf("звезда" to "Небесное светило."), megabytes = 38)
}

/** Lets the network have the dictionary [id]. */
fun World.serves(id: String) {
    val zip = zipOf(starDict(mapOf("star" to "звезда")).mapKeys { "$id/$id${it.key}" })
    network += { asked ->
        val wanted = asked.url.encodedPath.endsWith("/$id.zip")
        if (wanted) MockResponse.Builder().body(Buffer().write(zip)).build() else null
    }
}
