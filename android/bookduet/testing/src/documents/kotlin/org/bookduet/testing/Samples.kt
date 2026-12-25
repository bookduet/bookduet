package org.bookduet.testing

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** One of the books in test-resources/samples. */
fun sample(name: String): ByteArray =
    checkNotNull(TestFolders::class.java.getResourceAsStream("/samples/$name")) { name }.use { it.readBytes() }

/** The zip [bytes] with files added, or in the place of those that are there. */
fun zipWith(bytes: ByteArray, vararg files: Pair<String, String>): ByteArray {
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { to ->
        ZipInputStream(bytes.inputStream()).use { from ->
            generateSequence { from.nextEntry }.filter { entry -> files.none { it.first == entry.name } }.forEach {
                to.putNextEntry(ZipEntry(it.name))
                from.copyTo(to)
            }
        }
        files.forEach { (name, text) ->
            to.putNextEntry(ZipEntry(name))
            to.write(text.toByteArray())
        }
    }
    return out.toByteArray()
}

/** What Adobe's protection adds to an EPUB. Nothing here is locked: it only says so. */
fun lockedByAdobe(epub: ByteArray) = zipWith(
    epub,
    "META-INF/rights.xml" to "<rights xmlns=\"http://ns.adobe.com/adept\"/>",
    "META-INF/encryption.xml" to """<encryption xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
        <EncryptedData xmlns="http://www.w3.org/2001/04/xmlenc#">
        <EncryptionMethod Algorithm="http://www.w3.org/2001/04/xmlenc#aes128-cbc"/></EncryptedData></encryption>"""
)

/** A Kindle book that says it is locked: the field of its first record that names the kind of lock. */
@Suppress("MagicNumber") // Where the first record is said to be, and the field in it.
fun lockedByAmazon(kindle: ByteArray) = kindle.copyOf().also {
    val first = (0 until Int.SIZE_BYTES).fold(0) { at, byte -> at shl 8 or (it[78 + byte].toInt() and 0xFF) }
    it[first + 13] = 2
}
