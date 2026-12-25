package org.bookduet.player.text

import android.content.Context
import android.net.Uri
import app.tfdn.lirelle.core.reader.archive.EpubArchive
import dev.zacsweers.metro.Inject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.Path.Companion.toOkioPath
import org.bookduet.sources.Opened
import org.bookduet.sources.Saver
import org.bookduet.sources.SourceProblem
import org.bookduet.store.Copy

/** Reads the text of a copy, wherever it is. */
@Inject
internal class Texts(private val context: Context, private val saver: Saver) {

    suspend fun of(copy: Copy, language: String?): BookText = withContext(Dispatchers.IO) {
        val here = saver.here(copy) as? Opened.Here ?: throw SourceProblem.Broken("no file")
        try {
            read(here, language?.let(::localeOf))
        } catch (_: FileNotFoundException) {
            throw SourceProblem.NotFound()
        } catch (problem: IOException) {
            throw SourceProblem.Broken("can't be read", problem)
        } catch (_: SecurityException) {
            // The app may no longer look into the folder.
            throw SourceProblem.NotFound()
        }.also { if (it.chapters.isEmpty()) throw SourceProblem.Broken("no text") }
    }

    /** What a file is, its first bytes say better than its name. */
    private fun read(here: Opened.Here, language: Locale?): BookText {
        if (!open(here).use { it.isZip() }) return open(here).use { Fb2(language).read(it) }
        val inside = open(here).use { stream ->
            fb2In(ZipInputStream(stream, Charsets.ISO_8859_1))?.let {
                Fb2(language).read(it)
            }
        }
        return inside
            ?: archive(here) { EpubArchive(it.toOkioPath()).use { archive -> Epub(archive, language).read() } }
    }

    private fun InputStream.isZip() = read() == 'P'.code && read() == 'K'.code

    /**
     * Many FB2 are kept zipped, one in each archive. Old programs wrote the names in the letters of their own country,
     * but the end of a name is the same in all of them. An EPUB is a zip too, and says so at its start.
     */
    private fun fb2In(zip: ZipInputStream): InputStream? =
        generateSequence { zip.nextEntry }.takeWhile { it.name != "mimetype" && !it.name.startsWith("META-INF/") }
            .firstOrNull { it.name.endsWith(".fb2", ignoreCase = true) }?.let { zip }

    private fun open(here: Opened.Here): InputStream = BufferedInputStream(
        if (here.address.startsWith("/")) File(here.address).inputStream() else ofOtherApp(Uri.parse(here.address))
    )

    private fun ofOtherApp(file: Uri): InputStream = try {
        context.contentResolver.openInputStream(file)
    } catch (_: IllegalArgumentException) {
        // So Android's own folders say that a file isn't there.
        null
    } ?: throw FileNotFoundException()

    /** An archive is read from its end, which only a file can. */
    private fun <T> archive(here: Opened.Here, what: (File) -> T): T {
        if (here.address.startsWith("/")) return what(File(here.address))
        val file = File.createTempFile("read", null, context.cacheDir)
        return try {
            open(here).use { from -> file.outputStream().use(from::copyTo) }
            what(file)
        } finally {
            file.delete()
        }
    }
}
