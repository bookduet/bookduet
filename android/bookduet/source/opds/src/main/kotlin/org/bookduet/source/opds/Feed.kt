package org.bookduet.source.opds

import okhttp3.HttpUrl
import org.bookduet.sources.Facts
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile

/** One page of a catalogue, whichever version of OPDS it is written in. */
internal class Feed(
    val title: String,
    val books: List<FoundBook>,
    /** Whether it is a list of books, and not a front page that shows a few. */
    val isList: Boolean,
    /** The lists it leads to. */
    val lists: List<Step>,
    val next: HttpUrl?,
    val search: Search?,
    /** How many books there are with those on the pages after it, if it says so. */
    val inAll: Int?
) {
    class Step(val title: String, val address: HttpUrl, val rel: String = "")
}

/** Where to ask for books by their words. [template] has a place for them; without one it is a page that says it. */
internal class Search(val address: String, val template: Boolean)

/** One file of a book in a catalogue. */
internal class Offer(val format: String, val address: HttpUrl, val bytes: Long? = null)

/**
 * What the app calls a book in a catalogue. There is no other way back to it than through the lists it is in, so its
 * name has the addresses of its files.
 */
internal object Key {
    fun of(id: String, offers: List<Offer>) =
        (listOf(id.replace('\n', ' ')) + offers.map { "${it.format} ${it.address}" }).joinToString("\n")

    fun address(key: String, format: String): String? =
        key.lines().drop(1).find { it.startsWith("$format ") }?.substringAfter(' ')
}

/** What an entry says of a book. */
internal data class Said(
    val id: String?,
    val title: String,
    val authors: List<String>,
    val offers: List<Offer>,
    val about: String? = null,
    val language: String? = null,
    val year: Int? = null,
    val genres: List<String> = emptyList(),
    val series: String? = null,
    val seriesNumber: Double? = null,
    val pages: Int? = null,
    val minutes: Int? = null,
    val cover: HttpUrl? = null
) {
    fun asFound(): FoundBook? {
        val files = offers.distinctBy { it.format }.ifEmpty { return null }
        val lines = about?.lines().orEmpty()
        val facts = lines.mapNotNull(Fact::matchEntire).associate { it.groupValues[1] to it.groupValues[2] }
        val numbered = facts[Series]?.let(Numbered::matchEntire)
        return FoundBook(
            Key.of(id ?: title, files),
            title,
            authors.joinToString(", "),
            files.map { FoundFile(it.format, it.bytes) },
            series ?: numbered?.groupValues?.get(1),
            seriesNumber ?: numbered?.groupValues?.get(2)?.toDoubleOrNull(),
            Facts.language(language),
            lines.filterNot(Fact::matches).joinToString("\n").ifEmpty { null },
            genres.ifEmpty { facts[Tags]?.split(", ") }.orEmpty(),
            pages,
            minutes,
            year,
            isbn = id?.substringAfter("isbn:", "")?.filter(Char::isDigit)?.ifEmpty { null },
            cover?.toString()
        )
    }

    /** Calibre writes what the format has no place for above the description, as "SERIES: Name [2]". */
    private companion object {
        const val Tags = "TAGS"
        const val Series = "SERIES"
        val Fact = Regex("($Tags|$Series|RATING): (.*)")
        val Numbered = Regex("(.+) \\[([\\d.]+)]")
    }
}

internal object Rel {
    const val Files = "http://opds-spec.org/acquisition"
    const val Newest = "http://opds-spec.org/sort/new"
    private val Image = listOf("http://opds-spec.org/image", "http://opds-spec.org/cover", "x-stanza-cover-image")

    /** Whether the file may simply be fetched. What is sold, lent or cut short is of no use here. */
    fun isFree(rel: String) = rel == Files || rel == "$Files/open-access"

    /** Smaller is better. Null for what is no cover. */
    fun coverRank(rel: String): Int? = Image.indexOfFirst { rel.startsWith(it) }.takeIf { it >= 0 }
        ?.let { it * 2 + if ("thumbnail" in rel) 1 else 0 }
}

/** The app's name for a kind of file. Null for one it can't open. */
internal fun formatOf(type: String?, address: HttpUrl? = null): String? {
    val said = type?.substringBefore(';')?.trim()?.lowercase()
    if (said !in Vague) return Formats[said]
    val name = address?.pathSegments?.last()?.lowercase()?.removeSuffix(".zip") ?: return null
    return name.substringAfterLast('.', "").takeIf { it in Formats.values }
}

/** Kinds that say nothing: then the name of the file does. */
private val Vague = setOf(null, "", "application/zip", "application/octet-stream")

private val Formats = mapOf(
    "application/epub+zip" to "epub",
    "application/fb2" to "fb2",
    "application/fb2+xml" to "fb2",
    "application/fb2+zip" to "fb2",
    "application/x-fictionbook" to "fb2",
    "application/x-fictionbook+xml" to "fb2",
    "application/x-zip-compressed-fb2" to "fb2",
    "text/fb2+xml" to "fb2",
    "application/pdf" to "pdf",
    "application/x-mobipocket-ebook" to "mobi",
    "application/vnd.amazon.ebook" to "azw3",
    "application/x-mobi8-ebook" to "azw3",
    "application/vnd.comicbook+zip" to "cbz",
    "application/x-cbz" to "cbz",
    "application/vnd.comicbook-rar" to "cbr",
    "application/x-cbr" to "cbr",
    "application/x-cb7" to "cb7",
    "image/vnd.djvu" to "djvu",
    "text/plain" to "txt",
    "application/rtf" to "rtf",
    "audio/mpeg" to "mp3",
    "audio/mp4" to "m4b",
    "audio/x-m4b" to "m4b",
    "audio/ogg" to "ogg"
)
