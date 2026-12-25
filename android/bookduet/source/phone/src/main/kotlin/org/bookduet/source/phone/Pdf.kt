package org.bookduet.source.phone

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import java.io.ByteArrayOutputStream
import okio.IOException
import org.bookduet.store.Refused.Why

private const val Edge = 256 * 1024
private const val PictureHeight = 720
private const val PictureQuality = 90

/** Android's own reader counts the pages and draws the first. */
internal fun readPdf(bytes: Bytes): Found {
    val ends = endsOf(bytes)
    val info = namesInPdf(ends)
    return try {
        // It closes what it is given.
        PdfRenderer(bytes.file.dup()).use { pdf ->
            if (pdf.pageCount == 0) damaged()
            Found(info.copy(pages = pdf.pageCount), drawn(pdf))
        }
    } catch (_: SecurityException) {
        throw Unreadable(if ("EBX_HANDLER" in ends) Why.ProtectedByAdobe else Why.Protected, info.title, info.author)
    } catch (_: IOException) {
        // Unless it can't be read any more, which this says itself.
        bytes.read(0, 1)
        damaged()
    }
}

/** What a PDF says of itself is near its start or its end. */
private fun endsOf(bytes: Bytes): String {
    val edge = minOf(bytes.size, Edge.toLong()).toInt()
    return String(bytes.read(0, edge) + bytes.read(bytes.size - edge, edge), Charsets.ISO_8859_1)
}

/**
 * The title and the author, from the object that is there for them: bookmarks have titles too. Nothing when it is
 * compressed or out of sight, or when the file is encrypted: then the names are as well.
 */
internal fun namesInPdf(ends: String): Info {
    val (number, version) = Regex("/Info\\s+(\\d+)\\s+(\\d+)\\s+R").findAll(ends).lastOrNull()?.destructured
        ?.takeUnless { "/Encrypt" in ends } ?: return Info()
    val start = Regex("(?<!\\d)$number\\s+$version\\s+obj").findAll(ends).lastOrNull()?.range?.last ?: return Info()
    val names = ends.substring(start).substringBefore("endobj")
    return Info(title = said(names, "Title"), author = said(names, "Author")?.let(::personOf))
}

private fun drawn(pdf: PdfRenderer): ByteArray = pdf.openPage(0).use { page ->
    val picture = Bitmap.createBitmap(
        (PictureHeight * page.width / page.height).coerceIn(1, PictureHeight * 2),
        PictureHeight,
        Bitmap.Config.ARGB_8888
    )
    picture.eraseColor(Color.WHITE)
    page.render(picture, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
    ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.JPEG, PictureQuality, it) }.toByteArray()
        .also { picture.recycle() }
}

/** "/Title (The Raven)", or in hexadecimal. The names programs give by themselves aren't titles. */
@Suppress("MagicNumber") // Hexadecimal, and the mark that starts a text in UTF-16.
private fun said(text: String, what: String): String? {
    val found =
        Regex("/$what\\s*(?:\\(((?:[^()\\\\]|\\\\.)*)\\)|<([0-9A-Fa-f\\s]+)>)").findAll(text).lastOrNull()
            ?: return null
    val (plain, hex) = found.destructured
    val bytes = if (hex.isEmpty()) {
        unescaped(plain)
    } else {
        hex.filterNot { it.isWhitespace() }.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    }
    val isWide = bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()
    val said = if (isWide) String(bytes, Charsets.UTF_16) else repaired(String(bytes, Charsets.ISO_8859_1))
    return said.trim().takeUnless { it.isEmpty() || NotTitles.containsMatchIn(it) }
}

@Suppress("MagicNumber") // Codes of characters are octal in a PDF.
private fun unescaped(text: String): ByteArray = Regex("\\\\([0-7]{1,3}|.)").replace(text) {
    val code = it.groupValues[1]
    code.toIntOrNull(8)?.toChar()?.toString() ?: when (code) {
        "n", "r", "t" -> " "
        else -> code
    }
}.toByteArray(Charsets.ISO_8859_1)

private val NotTitles = Regex("(?i)^(untitled|unknown|microsoft word\\b.*|.*\\.(docx?|pdf|indd|qxd|tmp))$")
