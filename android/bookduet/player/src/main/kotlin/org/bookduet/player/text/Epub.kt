package org.bookduet.player.text

import android.text.Html
import android.util.Xml
import app.tfdn.lirelle.core.reader.archive.EpubArchive
import java.net.URLDecoder
import java.nio.charset.Charset
import java.util.Locale
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException

/** Reads the text of an EPUB, chapter by chapter as its contents name them. */
@Suppress("TooManyFunctions") // Short ones, for the parts of the format.
internal class Epub(private val archive: EpubArchive, private val language: Locale?) {
    private val chapters = ChapterMaker()

    private class Item(val path: String, val isContents: Boolean, val isNcx: Boolean)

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
                    "nav" in xml.getAttributeValue(null, "properties").orEmpty().split(' '),
                    xml.getAttributeValue(null, "media-type") == "application/x-dtbncx+xml"
                )
                "spine" -> spine = Spine(spineOf(xml), step)
            }
        }
        val contents = items.values.sortedByDescending { it.isContents }
            .firstOrNull { it.isContents || it.isNcx }?.let(::contentsOf).orEmpty().groupBy { it.path }
        spine.items.forEachIndexed { index, (id, linear) ->
            val item = items[id]?.takeIf { linear && !it.isContents } ?: return@forEachIndexed
            document(item.path, "/${spine.step}/${(index + 1) * 2}", contents[item.path].orEmpty(), language ?: told)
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

    private fun document(path: String, step: String, entries: List<Entry>, language: Locale?) {
        entries.find { it.id == null }?.let { chapters.start(it.title) }
        val starts = entries.filter { it.id != null }.associate { it.id to it.title }.toMutableMap()
        val text = textOf(path) ?: return
        val told = mutableListOf<() -> Unit>()
        try {
            val telling = Telling(step, language ?: Locale.ROOT) { told += { chapters.say(it) } }
            hear(parserOf(text), telling) { id ->
                val title = starts.remove(id) ?: return@hear
                telling.flush()
                told += { chapters.start(title) }
            }
        } catch (_: XmlPullParserException) {
            // Not quite XHTML. The page mends it in its own way, so its places aren't known here.
            told.clear()
            val telling = Telling(null, language ?: Locale.ROOT) { told += { chapters.say(it) } }
            Html.fromHtml(text, Html.FROM_HTML_MODE_COMPACT).lines().forEach {
                telling.text(it)
                telling.flush()
            }
        }
        told.forEach { it() }
    }

    private fun hear(xml: XmlPullParser, telling: Telling, onId: (String) -> Unit) {
        do {
            // A file may be empty.
            if (xml.next() == XmlPullParser.END_DOCUMENT) return
        } while (xml.eventType != XmlPullParser.START_TAG)
        while (xml.next() != XmlPullParser.END_DOCUMENT) {
            when (xml.eventType) {
                XmlPullParser.START_TAG -> {
                    xml.getAttributeValue(null, "id")?.let(onId)
                    telling.open(silent = xml.isSilent(), block = xml.name in Blocks)
                }
                // The last one is the end of the document itself.
                XmlPullParser.END_TAG -> if (xml.depth > 1) telling.close()
                XmlPullParser.TEXT -> telling.text(xml.text)
            }
        }
        telling.flush()
    }

    /** Pictures, scripts and notes: the eye may skip them, a voice should. */
    private fun XmlPullParser.isSilent() = name in Silent || getAttributeValue(null, "hidden") != null ||
        getAttributeValue(Ops, "type").orEmpty().split(' ').any { it in SilentTypes }

    private fun xmlOf(path: String): XmlPullParser? = textOf(path)?.let(::parserOf)

    private fun parserOf(text: String): XmlPullParser = Xml.newPullParser().apply {
        setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        setInput(text.reader())
    }

    private fun textOf(path: String): String? {
        val bytes = archive.readEntry(path) ?: return null
        val declared = Encoding.find(String(bytes, 0, minOf(bytes.size, HeadLength), Charsets.ISO_8859_1))
        val charset = declared?.let { runCatching { Charset.forName(it.groupValues[1]) }.getOrNull() } ?: Charsets.UTF_8
        return String(bytes, charset).removePrefix("\uFEFF").replace(Entity) { found ->
            // XML itself knows only five; the page knows them all.
            if (found.groupValues[1] in OfXml) found.value else Html.fromHtml(found.value, 0).toString()
        }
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
        const val Ops = "http://www.idpf.org/2007/ops"
        const val HeadLength = 200
        val Spaces = Regex("\\s+")
        val Encoding = Regex("^\\W*<\\?xml[^>]*encoding=[\"']([\\w.-]+)[\"']")
        val Entity = Regex("&(\\w+);")
        val OfXml = setOf("amp", "lt", "gt", "quot", "apos")
        val Silent = setOf(
            "head", "script", "style", "svg", "math", "audio", "video", "template", "rt", "rp", "object", "iframe"
        )
        val SilentTypes = setOf(
            "noteref", "footnote", "footnotes", "endnote", "endnotes", "rearnote", "rearnotes", "pagebreak", "toc"
        )
        val Blocks = setOf(
            "address", "article", "aside", "blockquote", "body", "br", "caption", "dd", "details", "dialog",
            "div", "dl", "dt", "fieldset", "figcaption", "figure", "footer", "form", "h1", "h2", "h3", "h4",
            "h5", "h6", "header", "hgroup", "hr", "li", "main", "nav", "ol", "p", "pre", "section", "table",
            "tbody", "td", "tfoot", "th", "thead", "tr", "ul"
        )

        /** The path in the archive that [href], written in the file [from], leads to, and the element there. */
        fun pathOf(from: String, href: String): Pair<String, String?> {
            val path = href.substringBefore('#')
            val id = href.substringAfter('#', "").ifEmpty { null }
            if (path.isEmpty()) return from to id
            val steps = ArrayDeque(from.split('/').dropLast(1))
            URLDecoder.decode(path.replace("+", "%2B"), "UTF-8").split('/').forEach {
                if (it == "..") steps.removeLastOrNull() else if (it != "." && it.isNotEmpty()) steps += it
            }
            return steps.joinToString("/") to id
        }
    }
}
