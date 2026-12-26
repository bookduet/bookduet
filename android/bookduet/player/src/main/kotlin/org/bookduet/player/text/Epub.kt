package org.bookduet.player.text

import java.net.URLDecoder
import java.nio.charset.Charset
import java.util.Locale
import org.bookduet.file.BookFiles
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException

/** Reads the text of an EPUB, or its first [most] sentences, chapter by chapter as its contents name them. */
@Suppress("TooManyFunctions") // Short ones, for the parts of the format.
internal class Epub(private val files: BookFiles, private val language: Locale?, most: Int = Int.MAX_VALUE) {
    private val chapters = ChapterMaker(most)

    private class Item(val path: String, val type: String?, val isContents: Boolean) {
        val isNcx get() = type == "application/x-dtbncx+xml"
    }

    /** A chapter starts at the element [id] of a file, or where the file does. */
    private class Entry(val path: String, val id: String?, val title: String)

    private class Spine(val items: List<Pair<String, Boolean>>, val step: Int)

    fun read(): BookText {
        val opf = xmlOf("META-INF/container.xml")?.let { container ->
            container.firstOrNull { it.name == "rootfile" }?.getAttributeValue(null, "full-path")
        } ?: return BookText(language, emptyList())
        val items = mutableMapOf<String, Item>()
        var told: Locale? = null
        var spine = Spine(emptyList(), 0)
        var step = 0
        xmlOf(opf)?.each { xml ->
            if (xml.depth == 2) step += 2
            when (xml.name) {
                "language" -> told = told ?: localeOf(xml.nextText().trim())
                "item" -> items[xml.getAttributeValue(null, "id").orEmpty()] = Item(
                    pathOf(opf, xml.getAttributeValue(null, "href").orEmpty()).first,
                    xml.getAttributeValue(null, "media-type"),
                    "nav" in xml.getAttributeValue(null, "properties").orEmpty().split(' ')
                )
                "spine" -> spine = Spine(spineOf(xml), step)
            }
        }
        val contents = items.values.sortedByDescending { it.isContents }
            .firstOrNull { it.isContents || it.isNcx }?.let(::contentsOf).orEmpty().groupBy { it.path }
        spine.items.forEachIndexed { index, (id, linear) ->
            val item = items[id]?.takeIf { linear && !it.isContents && !chapters.isFull } ?: return@forEachIndexed
            document(item, "/${spine.step}/${(index + 1) * 2}", contents[item.path].orEmpty(), language ?: told)
        }
        return BookText(language ?: told, chapters.all())
    }

    /** Which file comes after which, and whether it belongs to the running text. */
    private fun spineOf(xml: XmlPullParser): List<Pair<String, Boolean>> = buildList {
        val depth = xml.depth
        while (xml.goesOn(depth)) {
            if (xml.eventType == XmlPullParser.START_TAG && xml.name == "itemref") {
                add(xml.getAttributeValue(null, "idref").orEmpty() to (xml.getAttributeValue(null, "linear") != "no"))
            }
        }
    }

    private fun contentsOf(item: Item): List<Entry> {
        val all = mutableListOf<Entry>()
        var called = ""
        xmlOf(item.path)?.each { xml ->
            when {
                // An NCX says the title first, then where it is.
                item.isNcx && xml.name == "text" -> called = xml.nextText()
                item.isNcx && xml.name == "content" -> all.add(item, xml.getAttributeValue(null, "src"), called)
                item.isContents && xml.name == "nav" && xml.getAttributeValue(Ops, "type") !in setOf(null, "toc") ->
                    xml.pass()
                item.isContents && xml.name == "a" ->
                    xml.getAttributeValue(null, "href").let { all.add(item, it, xml.words()) }
            }
        }
        return all
    }

    private fun MutableList<Entry>.add(from: Item, href: String?, title: String) {
        val (path, id) = pathOf(from.path, href ?: return)
        val name = title.replace(Spaces, " ").trim()
        if (name.isNotEmpty()) add(Entry(path, id, name))
    }

    private fun document(item: Item, step: String, entries: List<Entry>, language: Locale?) {
        entries.find { it.id == null }?.let { chapters.start(it.title) }
        val starts = entries.filter { it.id != null }.map { ChapterStart("id", it.id.orEmpty(), it.title) }
        val text = textOf(item.path) ?: return
        chapters.hear(text, step, language ?: Locale.ROOT, starts, isXhtml = item.type != "text/html")
    }

    private fun xmlOf(path: String): XmlPullParser? = textOf(path)?.let { parserOf(withoutNames(it)) }

    private fun textOf(path: String): String? {
        val bytes = files.open(path)?.use { it.readNBytes(LongestDocument) } ?: return null
        val declared = Encoding.find(String(bytes, 0, minOf(bytes.size, HeadLength), Charsets.ISO_8859_1))
        val charset = declared?.let { runCatching { Charset.forName(it.groupValues[1]) }.getOrNull() } ?: Charsets.UTF_8
        return String(bytes, charset).removePrefix("\uFEFF")
    }

    private fun XmlPullParser.each(what: (XmlPullParser) -> Unit) {
        firstOrNull {
            what(it)
            false
        }
    }

    private fun XmlPullParser.firstOrNull(fits: (XmlPullParser) -> Boolean): XmlPullParser? {
        try {
            while (next() !=
                XmlPullParser.END_DOCUMENT
                ) if (eventType == XmlPullParser.START_TAG && fits(this)) return this
        } catch (_: XmlPullParserException) {
            // A damaged list is as good as what could be read of it.
        }
        return null
    }

    /** Whether more follows in the element at [outside]. A file may be cut short in the middle of it. */
    private fun XmlPullParser.goesOn(outside: Int) =
        next() != XmlPullParser.END_DOCUMENT && (eventType != XmlPullParser.END_TAG || depth > outside)

    private fun XmlPullParser.words(): String = buildString {
        val outside = depth
        while (goesOn(outside)) if (eventType == XmlPullParser.TEXT) append(text)
    }

    private companion object {
        const val HeadLength = 200

        /** No chapter is longer. One that isn't honest is not to fill the memory. */
        const val LongestDocument = 32 * 1024 * 1024
        val Spaces = Regex("\\s+")
        val Encoding = Regex("^\\W*<\\?xml[^>]*encoding=[\"']([\\w.-]+)[\"']")

        /** The path in the archive that [href], written in the file [from], leads to, and the element there. */
        fun pathOf(from: String, href: String): Pair<String, String?> {
            val path = href.substringBefore('#')
            val id = href.substringAfter('#', "").ifEmpty { null }
            if (path.isEmpty()) return from to id
            val steps = ArrayDeque(from.split('/').dropLast(1))
            decoded(path).split('/').forEach {
                if (it == "..") steps.removeLastOrNull() else if (it != "." && it.isNotEmpty()) steps += it
            }
            return steps.joinToString("/") to id
        }

        /** A name with a "%" that means nothing is a name as it is. */
        private fun decoded(path: String) = try {
            URLDecoder.decode(path.replace("+", "%2B"), "UTF-8")
        } catch (_: IllegalArgumentException) {
            path
        }
    }
}
