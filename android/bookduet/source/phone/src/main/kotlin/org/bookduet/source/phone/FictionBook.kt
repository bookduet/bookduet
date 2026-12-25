package org.bookduet.source.phone

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.Base64
import okio.Path.Companion.toPath
import okio.buffer
import org.xmlpull.v1.XmlPullParser

private const val MostHead = 4 * 1024 * 1024
private const val MostPicture = 32 * 1024 * 1024
private const val MostTag = 4 * 1024
private const val MostUnzipped = 256 * 1024 * 1024L

/** Reads the head and, from the end where they are, the cover. What is between only goes by. */
internal fun readFictionBook(stream: InputStream): Found {
    val file = Passing(stream)
    val head = file.upTo("</description>", MostHead) ?: damaged()
    val text = String(head, 0, minOf(head.size, MostTag), Charsets.ISO_8859_1)
    val encoding = Regex("^[^<]*<\\?xml[^>]*encoding=[\"']([^\"']+)").find(text)?.groupValues?.get(1)
        // Without a word on it, it is UTF-8, unless it can't be.
        ?: Cyrillic.name().takeIf { '\uFFFD' in head.decodeToString() }
    val (info, cover) = describedBy(head, encoding)
    val start = file.passed
    var picture: ByteArray? = null
    var end: Long? = null
    while (file.goTo("<binary")) {
        if (end == null) end = file.passed
        val tag = file.upTo(">", MostTag)?.decodeToString() ?: break
        if (cover != null && Regex("\\bid\\s*=\\s*[\"']${Regex.escape(cover)}[\"']").containsMatchIn(tag)) {
            picture = file.upTo("</binary", MostPicture)?.let(::decoded)
        }
    }
    // The page refuses one that breaks off, and so does this.
    if (!file.lastBytes().contains("</FictionBook")) damaged()
    val oneByte = !encoding.orEmpty().startsWith("utf", ignoreCase = true) && encoding != null
    val pages = pagesOf((end ?: file.passed) - start, info.title.orEmpty(), oneByte)
    return Found(info.copy(pages = pages), picture)
}

private fun decoded(picture: ByteArray): ByteArray? = try {
    Base64.getMimeDecoder().decode(picture.copyOf(picture.size - "</binary".length))
} catch (_: IllegalArgumentException) {
    null
}

private fun describedBy(head: ByteArray, encoding: String?): Pair<Info, String?> {
    var info = Info()
    var cover: String? = null
    val authors = mutableListOf<String>()
    var isBook = false
    xmlOf(head.inputStream(), encoding).elements {
        when (name) {
            "FictionBook" -> isBook = true
            "genre" -> info = info.copy(genres = (info.genres + listOfNotNull(genreOf(textInside()))).distinct())
            "author" -> personHere()?.let(authors::add)
            "book-title" -> info = info.copy(title = textInside())
            "annotation" -> info = info.copy(about = textInside(apart = setOf("p", "v", "subtitle")).ifEmpty { null })
            "date" -> info = info.copy(year = yearHere())
            "image" -> cover = cover ?: of("href")?.removePrefix("#")
            "lang" -> info = info.copy(language = textInside().ifEmpty { null })
            "sequence" -> info = info.inSeries(of("name"), of("number"))
            "isbn" -> info = info.copy(isbn = isbnOf(textInside()))
            // What follows is about the file and about the book it was translated from.
            "src-title-info", "document-info" -> textInside()
        }
        true
    }
    if (!isBook) damaged()
    return info.copy(author = authors.joinToString().ifEmpty { null }) to cover
}

/** The attribute is for programs: the text may say "in the spring". */
private fun XmlPullParser.yearHere() = yearOf(of("value")) ?: yearOf(textInside())

/** The first series named is the author's, the next ones are publishers'. */
private fun Info.inSeries(name: String?, number: String?) =
    if (series != null || name.isNullOrBlank()) this else copy(series = name, seriesNumber = number?.toDoubleOrNull())

/** First and last name: other places leave out the one in the middle, and it must be the same person there. */
private fun XmlPullParser.personHere(): String? {
    val names = mutableMapOf<String, String>()
    val start = depth
    while (next() != XmlPullParser.END_DOCUMENT &&
        !(eventType == XmlPullParser.END_TAG && depth == start)
    ) {
        if (eventType == XmlPullParser.START_TAG) names[name] = textInside()
    }
    return listOf("first-name", "last-name").mapNotNull { names[it]?.ifEmpty { null } }.joinToString(" ")
        .ifEmpty { names["nickname"].orEmpty() }.ifEmpty { null }
}

/** FictionBook has codes for genres, such as "sf_fantasy" and "det_classic". */
private fun genreOf(code: String): String? = Genres.firstOrNull { code.startsWith(it.first) }?.second

// The longer one first where two begin alike.
private val Genres = listOf(
    "sf_fantasy" to "Fantasy", "sf_horror" to "Horror", "sf_history" to "Alternative history",
    "sf" to "Science fiction", "fantasy" to "Fantasy", "det" to "Crime", "thriller" to "Thriller",
    "prose_history" to "Historical fiction",
    "prose_su_classics" to "Classics", "prose_rus_classic" to "Classics", "prose_classic" to "Classics",
    "literature_19" to "Classics", "prose" to "Fiction", "love_sf" to "Fantasy", "love" to "Romance",
    "adv" to "Adventure", "child" to "Children's books", "poetry" to "Poetry", "dramaturgy" to "Drama",
    "antique" to "Classics", "sci_history" to "History", "sci_psychology" to "Psychology",
    "sci_philosophy" to "Philosophy", "sci" to "Science", "comp" to "Computers", "nonf_biography" to "Biography",
    "nonf" to "Non-fiction", "religion" to "Religion", "humor" to "Humour", "home" to "Home", "ref" to "Reference"
)

/** Looks for marks in a stream that goes by once. A mark starts with a letter it has nowhere else. */
private class Passing(private val stream: InputStream) {
    private val buffer = ByteArray(BufferSize)
    private var at = 0
    private var end = 0
    private val last = ByteArray(LastSize)

    var passed = 0L
        private set

    /** Everything up to and with [mark]. Null when it isn't there, or not within [most] bytes. */
    fun upTo(mark: String, most: Int): ByteArray? {
        val kept = ByteArrayOutputStream()
        return kept.takeIf { find(mark, most) { byte -> kept.write(byte) } }?.toByteArray()
    }

    fun goTo(mark: String): Boolean = find(mark, null) {}

    fun lastBytes(): String {
        val from = (passed % LastSize).toInt()
        return String(last, from, LastSize - from, Charsets.ISO_8859_1) + String(last, 0, from, Charsets.ISO_8859_1)
    }

    private inline fun find(mark: String, most: Int?, each: (Int) -> Unit): Boolean {
        var same = 0
        var count = 0
        while (same < mark.length) {
            if (at == end) {
                end = stream.read(buffer)
                at = 0
                if (end <= 0) return false.also { end = 0 }
            }
            val byte = buffer[at++]
            last[(passed++ % LastSize).toInt()] = byte
            each(byte.toInt())
            same = if (byte == mark[same].code.toByte()) same + 1 else if (byte == mark[0].code.toByte()) 1 else 0
            if (most != null && ++count > most) return false
        }
        return true
    }

    private companion object {
        const val BufferSize = 64 * 1024
        const val LastSize = 1024
    }
}

/** Hands the book in a zip to [read]. A few megabytes can become more than the phone has room for: that is no book. */
internal fun <T> zippedFictionBook(bytes: Bytes, read: (InputStream) -> T): T {
    val zip = bytes.unzipped()
    val book =
        zip.listRecursively("/".toPath()).firstOrNull { it.name.endsWith(".fb2", ignoreCase = true) } ?: damaged()
    if ((zip.metadata(book).size ?: 0) > MostUnzipped) damaged()
    return zip.source(book).buffer().inputStream().use(read)
}
