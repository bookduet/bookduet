package org.bookduet.screen.reader.file

import android.util.Xml
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipFile
import org.bookduet.screen.reader.page.BookFiles
import org.bookduet.screen.reader.page.isPlain
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException

private const val Container = "META-INF/container.xml"
private const val Encryption = "META-INF/encryption.xml"

/** Any of these means that the book is locked to an account: Adobe's, Readium's or Apple's. */
private val Locks = listOf("META-INF/rights.xml", "META-INF/license.lcpl", "META-INF/sinf.xml")

/** Fonts hidden from copying, which the engine puts right. Anything else is a real lock. */
private val HiddenFonts = setOf("http://www.idpf.org/2008/embedding", "http://ns.adobe.com/pdf/enc#RC")

/** No honest book comes near these; one that isn't is not to fill the memory. */
private const val MostEntries = 50_000
private const val LongestXml = 1024 * 1024
private const val LongestEntry = 512L * 1024 * 1024

/** An EPUB, read from its zip as the page asks. */
internal class Epub(private val zip: ZipFile) : BookFiles {
    override val format = BookFiles.Format.Epub

    override val entries: Map<String, Long> = zip.entries().asSequence()
        .filter { !it.isDirectory && isPlain(it.name) && it.size in 0..LongestEntry }
        .associate { it.name to it.size }

    override fun open(entry: String): InputStream? = if (entry in entries) {
        zip.getEntry(entry)?.let(zip::getInputStream)
    } else {
        null
    }

    override fun close() = zip.close()
}

internal fun isEpub(zip: ZipFile) = zip.getEntry(Container) != null

/** Throws [CantOpen] for one that is locked or has nothing to open. */
internal fun checkEpub(zip: ZipFile) {
    if (Locks.any { zip.getEntry(it) != null } || isLocked(zip)) throw CantOpen(Why.Protected)
    val packages = attributes(zip, Container, "rootfile", "full-path").orEmpty()
    val whole = zip.size() <= MostEntries && packages.any { it.isNotEmpty() && zip.getEntry(it)?.isDirectory == false }
    if (!whole) throw CantOpen(Why.Damaged)
}

/** What can't be read counts as locked: better to say so than to show garbled pages. */
private fun isLocked(zip: ZipFile): Boolean {
    if (zip.getEntry(Encryption) == null) return false
    val ways = attributes(zip, Encryption, "EncryptionMethod", "Algorithm")
    return ways == null || ways.any { it !in HiddenFonts }
}

/** The [attribute] of every [element] in the file at [path], or null when it can't be read. */
private fun attributes(zip: ZipFile, path: String, element: String, attribute: String): List<String>? = try {
    zip.getEntry(path)?.let { entry -> zip.getInputStream(entry).use { it.readNBytes(LongestXml + 1) } }
        ?.takeIf { it.size <= LongestXml }
        ?.let { attributes(it, element, attribute) }
} catch (_: IOException) {
    null
} catch (_: XmlPullParserException) {
    null
}

/** A doctype is refused where it stands: the names it gives can stand for gigabytes, and no EPUB needs one here. */
private fun attributes(xml: ByteArray, element: String, attribute: String): List<String> {
    val parser = Xml.newPullParser()
    parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
    parser.setInput(xml.inputStream(), null)
    return buildList {
        var token = parser.nextToken()
        while (token != XmlPullParser.END_DOCUMENT) {
            if (token == XmlPullParser.DOCDECL) throw XmlPullParserException("A doctype")
            if (token == XmlPullParser.START_TAG && parser.name == element) {
                add(parser.getAttributeValue(null, attribute).orEmpty())
            }
            token = parser.nextToken()
        }
    }
}
