package org.bookduet.file

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.core.graphics.createBitmap
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile

/** A book of pictures, shown to the page as an EPUB with a picture on each of its pages. */
internal abstract class Pictures(private val count: Int, private val rightToLeft: Boolean = false) : PicturePages {
    override val pageCount get() = count
    override val format = BookFiles.Format.Epub

    // All of a size: what counts is how many of them there are.
    override val entries: Map<String, Long> by lazy {
        buildMap {
            put(Container, 1)
            put(Package, 1)
            repeat(count) { index ->
                put(page(index), SameSize)
                put(picture(index), 1)
            }
        }
    }

    abstract fun sizeOf(index: Int): Pair<Int, Int>

    abstract fun draw(index: Int): InputStream?

    override fun open(entry: String): InputStream? {
        val index = Numbered.matchEntire(entry)?.groupValues?.get(1)?.toInt()?.takeIf { it < count }
        return when {
            entry == Container -> ContainerXml.byteInputStream()
            entry == Package -> packageXml().byteInputStream()
            index == null -> null
            entry == page(index) -> pageXml(index).byteInputStream()
            else -> draw(index)
        }
    }

    private fun packageXml() = buildString {
        append("""<?xml version="1.0"?><package xmlns="http://www.idpf.org/2007/opf" version="3.0">""")
        // The engine wants a title, which nobody sees.
        append("""<metadata><dc:title xmlns:dc="http://purl.org/dc/elements/1.1/">Pictures</dc:title>""")
        append("""<meta property="rendition:layout">pre-paginated</meta></metadata><manifest>""")
        repeat(count) {
            append("""<item id="p$it" href="${page(it)}" media-type="application/xhtml+xml"/>""")
            append("""<item id="i$it" href="${picture(it)}" media-type="image/jpeg"/>""")
        }
        append("""</manifest><spine page-progression-direction="${if (rightToLeft) "rtl" else "ltr"}">""")
        repeat(count) { append("""<itemref idref="p$it"/>""") }
        append("</spine></package>")
    }

    private fun pageXml(index: Int): String {
        val (width, height) = sizeOf(index)
        return """<html xmlns="http://www.w3.org/1999/xhtml"><head><title/>""" +
            """<meta name="viewport" content="width=$width, height=$height"/></head>""" +
            """<body style="margin:0"><img src="${picture(index)}" alt="" """ +
            """style="display:block;width:${width}px;height:${height}px"/></body></html>"""
    }

    private companion object {
        const val Container = "META-INF/container.xml"
        const val Package = "book.opf"
        const val SameSize = 1000L
        const val ContainerXml = """<?xml version="1.0"?>""" +
            """<container xmlns="urn:oasis:names:tc:opendocument:xmlns:container" version="1.0"><rootfiles>""" +
            """<rootfile full-path="book.opf" media-type="application/oebps-package+xml"/></rootfiles></container>"""
        val Numbered = Regex("""(\d+)\.(?:xhtml|jpg)""")

        fun page(index: Int) = "$index.xhtml"

        fun picture(index: Int) = "$index.jpg"
    }
}

private val PictureNames = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp")

/** Mac's own files and hidden ones aren't pages. */
internal fun picturesIn(zip: ZipFile): List<String> = zip.entries().asSequence()
    .filter { !it.isDirectory && isPlain(it.name) && it.name.substringAfterLast('.').lowercase() in PictureNames }
    .map { it.name }
    .filterNot { it.startsWith("__MACOSX/") || it.substringAfterLast('/').startsWith('.') }
    .sortedWith(ByNumbers)
    .toList()

/** Page 10 comes after page 9. */
internal val ByNumbers = Comparator<String> { a, b ->
    val (left, right) = listOf(a, b).map { name ->
        Digits.replace(name.lowercase()) {
            it.value.padStart(LongestNumber, '0')
        }
    }
    left.compareTo(right)
}
private val Digits = Regex("""\d+""")
private const val LongestNumber = 12

/** A comic: pictures in a zip. */
internal class Comic(private val zip: ZipFile, private val names: List<String>) :
    Pictures(names.size, isManga(zip)) {

    override fun sizeOf(index: Int): Pair<Int, Int> {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        draw(index)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        return bounds.outWidth.coerceAtLeast(1) to bounds.outHeight.coerceAtLeast(1)
    }

    override fun draw(index: Int): InputStream? = zip.getEntry(names[index])?.let(zip::getInputStream)

    override fun wordsOn(page: Int): String? = null

    override fun close() = zip.close()

    private companion object {
        /** Said by the file that comic libraries put beside the pictures. */
        fun isManga(zip: ZipFile): Boolean = zip.getEntry("ComicInfo.xml")?.let { info ->
            zip.getInputStream(info).use { it.readNBytes(LongestInfo).decodeToString() }
        }?.contains("<Manga>YesAndRightToLeft</Manga>") ?: false

        const val LongestInfo = 256 * 1024
    }
}

/** Android 14 draws a PDF, but doesn't tell what it says. */
@get:ChecksSdkIntAtLeast(api = Build.VERSION_CODES.VANILLA_ICE_CREAM)
val tellsWordsOfPdf: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM

/** Each page is drawn when the page asks for it, larger than the screen so that small print can be enlarged. */
internal class Pdf private constructor(private val pages: PdfRenderer) : Pictures(pages.pageCount) {

    override fun sizeOf(index: Int): Pair<Int, Int> = synchronized(pages) {
        pages.openPage(index).use { it.width to it.height }
    }

    override fun draw(index: Int): InputStream = synchronized(pages) {
        pages.openPage(index).use { page ->
            val scale = Longest.toFloat() / maxOf(page.width, page.height)
            val picture = createBitmap(
                (page.width * scale).toInt().coerceAtLeast(1),
                (page.height * scale).toInt().coerceAtLeast(1)
            )
            picture.eraseColor(Color.WHITE)
            page.render(picture, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            val bytes = ByteArrayOutputStream()
            picture.compress(Bitmap.CompressFormat.JPEG, Quality, bytes)
            picture.recycle()
            bytes.toByteArray().inputStream()
        }
    }

    override fun wordsOn(page: Int): String? = when {
        !tellsWordsOfPdf -> null
        else -> synchronized(pages) {
            try {
                pages.openPage(page).use { one -> one.textContents.joinToString("\n") { it.text } }
            } catch (_: IllegalStateException) {
                // A damaged page is an empty one: the others can still be read.
                ""
            }
        }
    }

    override fun close() = synchronized(pages) { pages.close() }

    companion object {
        private const val Longest = 2600
        private const val Quality = 88

        /** Throws [SecurityException] for one with a password. */
        fun of(file: File) = Pdf(PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)))
    }
}
