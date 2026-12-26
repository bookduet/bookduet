package org.bookduet.player.text

import android.text.Html
import android.util.Xml
import java.util.Locale
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.select.NodeTraversor
import org.jsoup.select.NodeVisitor
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException

internal const val Ops = "http://www.idpf.org/2007/ops"

/** A chapter called [title] starts at the first element of a document whose [attribute] is [value]. */
internal data class ChapterStart(val attribute: String, val value: String, val title: String)

/**
 * Hears [text], one of the documents a book is made of. [step] is its place in the book, as in "/6/4". What isn't quite
 * XHTML is mended as the page does it, which is as a browser does, so that places in it are the same there. A text that
 * [isXhtml] can't be is taken as HTML at once.
 */
internal fun ChapterMaker.hear(
    text: String,
    step: String,
    language: Locale,
    starts: List<ChapterStart>,
    isXhtml: Boolean = true
) {
    fun document() = Document(step, language, starts)
    val asXhtml = try {
        // Only what says it is XHTML may use other names than XML's five. The parser refuses the rest, as the page's.
        val named = if (Xhtml.containsMatchIn(text)) withoutNames(text) else text
        if (isXhtml) document().apply { hearXml(parserOf(named)) } else null
    } catch (_: XmlPullParserException) {
        null
    }
    val document = asXhtml ?: document().apply { hearHtml(text) }
    document.told.forEach { it(this) }
}

private val Xhtml = Regex("""<!DOCTYPE\s+html\s+PUBLIC\s+["']-//\w+//DTD XHTML""", RegexOption.IGNORE_CASE)
private val Named = Regex("&\\w+;")
private val OfXml = setOf("amp", "lt", "gt", "quot", "apos")

/** Android's parser drops the letters whose names it doesn't know, such as "&rsquo;". */
internal fun withoutNames(text: String): String {
    val known = OfXml.associate { "&$it;" to "&$it;" }.toMutableMap()
    return text.replace(Named) { found ->
        known.getOrPut(found.value) { Html.fromHtml(found.value, 0).toString() }
    }
}

internal fun parserOf(text: String): XmlPullParser = Xml.newPullParser().apply {
    setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
    setInput(text.reader())
}

/** Keeps what it hears until the end: a document that turns out to be wrong in the middle is heard anew. */
private class Document(step: String, language: Locale, starts: List<ChapterStart>) {
    val told = mutableListOf<ChapterMaker.() -> Unit>()
    private val telling = Telling(step, language) { sentence -> told += { say(sentence) } }

    /** The titles by attribute and value: a file may have many elements and many chapters. */
    private val awaited = starts.groupBy { it.attribute }
        .mapValues { (_, all) -> all.associate { it.value to it.title }.toMutableMap() }

    fun hearXml(xml: XmlPullParser) {
        do {
            // A file may be empty.
            if (xml.next() == XmlPullParser.END_DOCUMENT) return
        } while (xml.eventType != XmlPullParser.START_TAG)
        if (xml.namespace.isNullOrEmpty()) throw XmlPullParserException("The page takes this as HTML")
        while (xml.next() != XmlPullParser.END_DOCUMENT) {
            when (xml.eventType) {
                XmlPullParser.START_TAG -> open(xml.name, xml.getAttributeValue(Ops, "type")) {
                    xml.getAttributeValue(null, it)
                }
                // The last one is the end of the document itself.
                XmlPullParser.END_TAG -> if (xml.depth > 1) telling.close()
                XmlPullParser.TEXT -> telling.text(xml.text)
            }
        }
        telling.flush()
    }

    fun hearHtml(text: String) {
        // As a browser does, for which each of them is one letter.
        val lines = text.replace("\r\n", "\n").replace('\r', '\n')
        val root = Jsoup.parse(lines).root().firstElementChild() ?: return
        NodeTraversor.traverse(
            object : NodeVisitor {
                override fun head(node: Node, depth: Int) {
                    if (node is TextNode) telling.text(node.wholeText)
                    if (node is Element && node !== root) {
                        open(node.normalName(), node.attr("epub:type")) { name ->
                            node.attr(name).takeIf { node.hasAttr(name) }
                        }
                    }
                }

                override fun tail(node: Node, depth: Int) {
                    if (node is Element && node !== root) telling.close()
                }
            },
            root
        )
        telling.flush()
    }

    private fun open(name: String, type: String?, attribute: (String) -> String?) {
        val title = awaited.firstNotNullOfOrNull { (name, titles) -> attribute(name)?.let(titles::remove) }
        if (title != null) {
            telling.flush()
            told += { start(title) }
        }
        val isNote = type.orEmpty().split(' ').any { it in SilentTypes }
        telling.open(
            silent = isNote || name in Silent || attribute("hidden") != null,
            block = name in Blocks,
            isLink = name == "a"
        )
    }

    /** Pictures, scripts and notes: the eye may skip them, a voice should. */
    private companion object {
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
    }
}
