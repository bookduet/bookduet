package org.bookduet.file

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import dev.zacsweers.metro.Inject
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.nio.charset.Charset
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipException
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Opens the file of a book, whatever it is, in a way the page and the voice can read. */
@Inject
class Opener(private val context: Context) {

    /** [address] is a path or a `content:` address. Throws [CantOpen]. */
    suspend fun open(address: String, title: String): BookFiles = withContext(Dispatchers.IO) {
        try {
            open(fileAt(address), title)
        } catch (problem: FileNotFoundException) {
            throw CantOpen(Why.Gone, problem)
        } catch (problem: SecurityException) {
            throw CantOpen(Why.Gone, problem)
        } catch (problem: IOException) {
            throw CantOpen(Why.Damaged, problem)
        }
    }

    private fun open(file: File, title: String): BookFiles = when (kindOf(file)) {
        Kind.Zip -> inZip(file, title)
        Kind.Kindle -> WholeFile(file, BookFiles.Format.Kindle)
        Kind.FictionBook -> WholeFile(readable(file), BookFiles.Format.FictionBook)
        Kind.Text -> WholeFile(made(file) { fictionBookOf(file, title, it) }, BookFiles.Format.FictionBook)
        Kind.Pdf -> try {
            Pdf.of(file)
        } catch (problem: SecurityException) {
            throw CantOpen(Why.Protected, problem)
        }
        Kind.Rar -> throw CantOpen(Why.Rar)
        Kind.Kfx -> throw CantOpen(Why.Kfx)
        Kind.KfxProtected -> throw CantOpen(Why.Protected)
        Kind.Unknown -> throw CantOpen(Why.Unknown)
    }

    private fun inZip(file: File, title: String): BookFiles {
        val zip = zipOf(file)
        // Only a book that is read from the zip itself keeps it open.
        var kept = false
        try {
            if (isEpub(zip)) {
                checkEpub(zip)
                return Epub(zip).also { kept = true }
            }
            val pictures = picturesIn(zip)
            val book = zip.largest(Zipped)
            if (book == null && pictures.isNotEmpty()) return Comic(zip, pictures).also { kept = true }
            val unpacked = (book ?: zip.largest(setOf("txt")))?.let {
                made(file) { to -> zip.getInputStream(it).use { from -> from.copyAtMost(LongestBook, to) } }
            }?.takeIf { kindOf(it) != Kind.Zip }
            return open(unpacked ?: throw CantOpen(Why.Unknown), title)
        } finally {
            if (!kept) zip.close()
        }
    }

    private fun ZipFile.largest(kinds: Set<String>) = entries().asSequence()
        .filter { !it.isDirectory && it.name.substringAfterLast('.').lowercase() in kinds }.maxByOrNull { it.size }

    /** The page reads everything but UTF-16, which it is given as UTF-8. */
    private fun readable(file: File): File {
        val encoding = encodingByMark(file.inputStream().use { it.readNBytes(Mark) })
        if (encoding == null || encoding == Charsets.UTF_8) return file
        return made(file) { to ->
            file.bufferedReader(encoding).use { from ->
                to.bufferedWriter().use { out ->
                    out.write("""<?xml version="1.0" encoding="utf-8"?>""")
                    val start = CharArray(Mark).let { String(it, 0, from.read(it).coerceAtLeast(0)) }
                    out.write(start.trimStart('\uFEFF').replace(Declaration, ""))
                    from.copyTo(out)
                }
            }
        }
    }

    /** Another app's file is copied: the page reads here and there in it, which such an app needn't allow. */
    private fun fileAt(address: String): File {
        if (!address.startsWith("content:")) return File(address).takeIf { it.isFile } ?: throw FileNotFoundException()
        val from = address.toUri()
        // Android's own folders say with an IllegalArgumentException that a file isn't there.
        val file = try {
            made("$address ${stampOf(from)}") { to ->
                val bytes = requireNotNull(context.contentResolver.openInputStream(from))
                bytes.use { input -> to.outputStream().use(input::copyTo) }
            }
        } catch (_: IllegalArgumentException) {
            null
        }
        return file ?: throw FileNotFoundException()
    }

    private fun stampOf(file: Uri): String = context.contentResolver.query(file, null, null, null, null)?.use { row ->
        if (!row.moveToFirst()) return@use ""
        listOf("_size", "last_modified").joinToString(" ") { name ->
            row.getColumnIndex(name).takeIf { it >= 0 }?.let(row::getString).orEmpty()
        }
    }.orEmpty()

    private fun made(from: File, make: (File) -> Unit) =
        made("${from.path} ${from.length()} ${from.lastModified()}", make)

    /**
     * What [make] writes for a file that [name] tells from all others, or what it wrote before. The page and the voice
     * may open the same book at once: then one waits for the other, and nobody for another book.
     */
    private fun made(name: String, make: (File) -> Unit): File {
        val code = MessageDigest.getInstance("SHA-256").digest(name.toByteArray()).toHexString()
        return synchronized(Making.computeIfAbsent(code) { Any() }) {
            val folder = File(context.cacheDir, "opened").apply { mkdirs() }
            val file = folder.resolve(code)
            if (!file.exists()) {
                val half = folder.resolve("$code.part")
                try {
                    make(half)
                    if (!half.renameTo(file)) throw IOException("Can't keep it")
                } finally {
                    half.delete()
                }
            }
            file.setLastModified(System.currentTimeMillis())
            clear(folder)
            file
        }
    }

    private fun InputStream.copyAtMost(most: Long, to: File) = to.outputStream().use { out ->
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var left = most
        while (true) {
            val read = read(buffer)
            if (read < 0) break
            left -= read
            if (left < 0) throw CantOpen(Why.Damaged)
            out.write(buffer, 0, read)
        }
    }

    private companion object {
        val Making = ConcurrentHashMap<String, Any>()
        const val Mark = 1024

        /** What is often packed in a zip of its own, such as a `.fb2.zip`. A text may be about a comic. */
        val Zipped = setOf("fb2", "mobi", "azw3", "prc", "pdf")
        const val LongestBook = 256L * 1024 * 1024
        val Declaration = Regex("""^\s*<\?xml.*?\?>""", RegexOption.DOT_MATCHES_ALL)
    }
}

/** Old Windows programs write names in the letters of their own country. Only their order and endings matter here. */
private fun zipOf(file: File): ZipFile = try {
    ZipFile(file)
} catch (_: ZipException) {
    try {
        ZipFile(file, Charset.forName("IBM866"))
    } catch (problem: ZipException) {
        throw CantOpen(Why.Damaged, problem)
    }
}

private const val Kept = 12
private const val LongAgo = 24 * 60 * 60 * 1000L

/** Keeps the last files in [folder]. What is half made may still be on its way, unless it is from long ago. */
private fun clear(folder: File) {
    val (halves, whole) = folder.listFiles().orEmpty().partition { it.name.endsWith(".part") }
    whole.sortedByDescending(File::lastModified).drop(Kept).forEach { it.delete() }
    halves.filter { it.lastModified() < System.currentTimeMillis() - LongAgo }.forEach { it.delete() }
}
