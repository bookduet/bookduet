package org.bookduet.screen.reader.file

import java.io.File
import java.io.RandomAccessFile

/** What a file is, as its first bytes say. Its name is often wrong: a CBR may be a zip, and an AZW3 a MOBI. */
internal enum class Kind { Zip, Kindle, Kfx, KfxProtected, Pdf, Rar, FictionBook, Text, Unknown }

private const val Head = 4096
private const val PalmType = 60
private const val PalmTypeLength = 8
private const val Zero: Byte = 0

internal fun kindOf(file: File): Kind {
    val head = headOf(file)
    val latin = head.toString(Charsets.ISO_8859_1)
    return when {
        latin.startsWith("PK\u0003\u0004") -> Kind.Zip
        latin.startsWith("%PDF") -> Kind.Pdf
        latin.startsWith("Rar!") || latin.startsWith("7z\u00BC\u00AF") -> Kind.Rar
        latin.startsWith("CONT\u0002") -> Kind.Kfx
        latin.startsWith("\u00EADRMION\u00EE") -> Kind.KfxProtected
        latin.drop(PalmType).take(PalmTypeLength) in setOf("BOOKMOBI", "TEXtREAd") -> Kind.Kindle
        "<FictionBook" in head.toString(encodingByMark(head) ?: Charsets.ISO_8859_1) -> Kind.FictionBook
        encodingByMark(head) != null || head.none { it == Zero } -> Kind.Text
        else -> Kind.Unknown
    }
}

private fun headOf(file: File): ByteArray {
    if (file.length() == 0L) throw CantOpen(Why.Damaged)
    return RandomAccessFile(file, "r").use { from ->
        ByteArray(minOf(Head.toLong(), from.length()).toInt()).also(from::readFully)
    }
}
