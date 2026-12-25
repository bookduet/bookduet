package org.bookduet.source.phone

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest
import okio.IOException
import org.bookduet.store.Books
import org.bookduet.store.FolderFiles

/** Pictures of books, taken out of them once and small, so that a list never opens a book. */
internal class Covers(context: Context) {
    private val folder = File(context.filesDir, "covers")

    /** Keeps [picture] for [doc] and says where. Null when it isn't a picture. */
    fun keep(doc: Doc, picture: ByteArray): String? {
        val small = try {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(picture))) { decoder, info, _ ->
                val times = minOf(1f, Width.toFloat() / info.size.width, Height.toFloat() / info.size.height)
                decoder.setTargetSize(
                    (info.size.width * times).toInt().coerceAtLeast(1),
                    (info.size.height * times).toInt().coerceAtLeast(1)
                )
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } catch (_: IOException) {
            return null
        }
        folder.mkdirs()
        // A new name for a changed file: who shows pictures remembers them by it.
        val file = folder.resolve(nameOf("${doc.key} ${doc.changedAt} ${doc.bytes}"))
        file.outputStream().use { small.compress(Bitmap.CompressFormat.JPEG, Quality, it) }
        small.recycle()
        return file.path
    }

    /** Deletes those that no book shows, nor one that was read but never made it into the library. */
    suspend fun tidy(books: Books, files: FolderFiles) {
        folder.listFiles().orEmpty().map { it.path }.chunked(AtOnce).forEach { some ->
            (some - books.shownOf(some).toSet() - files.coversOf(some).toSet()).forEach { File(it).delete() }
        }
    }

    private fun nameOf(key: String) =
        MessageDigest.getInstance("SHA-1").digest(key.toByteArray()).joinToString("") { "%02x".format(it) } + ".jpg"

    private companion object {
        // Sharp at the largest a cover is shown, on a book's own page.
        const val Width = 480
        const val Height = 720
        const val Quality = 85
        const val AtOnce = 5_000
    }
}
