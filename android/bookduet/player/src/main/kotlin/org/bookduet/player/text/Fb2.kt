package org.bookduet.player.text

import android.util.Xml
import java.io.InputStream
import java.util.Locale
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException

/** How the reader's page shows an element of an FB2 (foliate's fb2.js): what it knows in it, and nothing else. */
private class Shown(
    val block: Boolean = true,
    val special: Special? = null,
    val inside: () -> Map<String, Shown> = { emptyMap() }
)

private enum class Special { Picture, Stanza, Title }

private val Words: Map<String, Shown> =
    listOf("strong", "emphasis", "style", "a", "strikethrough", "sub", "sup", "code")
        .associateWith { Shown(block = false) { Words } } + ("image" to Shown(block = false, Special.Picture))
private val Paragraph = Shown { Words }
private val Lines = mapOf("p" to Paragraph, "empty-line" to Shown())
private val Table = mapOf("tr" to Shown { mapOf("th" to Paragraph, "td" to Paragraph) })
private val Poem: Map<String, Shown> = mapOf(
    "epigraph" to Shown { Section },
    "subtitle" to Paragraph,
    "text-author" to Paragraph,
    "date" to Paragraph,
    "stanza" to Shown(special = Special.Stanza) { mapOf("title" to Shown { Lines }, "subtitle" to Paragraph) }
)
private val Section: Map<String, Shown> = mapOf(
    "title" to Shown(special = Special.Title) { Lines },
    "epigraph" to Shown { Section },
    "image" to Shown(special = Special.Picture),
    "annotation" to Shown(),
    "section" to Shown { Section },
    "p" to Paragraph,
    "poem" to Shown { Poem },
    "subtitle" to Paragraph,
    "cite" to Shown { Section },
    "empty-line" to Shown(),
    "table" to Shown { Table },
    "text-author" to Paragraph
)
private val Body: Map<String, Shown> = mapOf(
    "image" to Shown(special = Special.Picture),
    "title" to Shown(special = Special.Title) { Lines },
    "epigraph" to Shown { Section },
    "section" to Shown { Section }
)

/** Reads the text of an FB2. Its pictures, which are most of a file, are passed by. */
internal class Fb2(private val language: Locale?) {
    private val chapters = ChapterMaker()
    private val xml: XmlPullParser = Xml.newPullParser().apply { setFeature(Relaxed, true) }
    private var told: Locale? = null

    /** How many documents the page has made of the book so far: one for each part of the first body. */
    private var documents = 0

    fun read(from: InputStream): BookText {
        xml.setInput(from, null)
        try {
            var bodies = 0
            while (xml.next() != XmlPullParser.END_DOCUMENT) {
                if (xml.eventType != XmlPullParser.START_TAG) continue
                when (xml.name) {
                    "lang" -> told = told ?: localeOf(xml.nextText().trim())
                    "body" -> body(first = bodies++ == 0)
                    "binary" -> pass()
                }
            }
        } catch (_: XmlPullParserException) {
            // A damaged end. What came before it can be read.
        }
        return BookText(language ?: told, chapters.all())
    }

    private fun body(first: Boolean) {
        // The first body is the book. Others are notes, unless they have no name.
        if (!first && xml.getAttributeValue(null, "name") != null) {
            documents++
            return pass()
        }
        val whole = if (first) null else newDocument().apply { open() }
        while (more()) {
            if (xml.eventType != XmlPullParser.START_TAG) continue
            val shown = Body[xml.name]
            if (shown == null) pass() else element(shown, whole ?: newDocument())
        }
        whole?.close()
    }

    /** Each has a head and a body, and the element in it. */
    private fun newDocument() = Telling("/6/${++documents * 2}", language ?: told ?: Locale.ROOT, chapters::say).apply {
        open(silent = true)
        close()
        open()
    }

    private fun element(shown: Shown, telling: Telling) {
        val title = shown.special == Special.Title
        if (title) chapters.headingStarts()
        val note = xml.name == "a" && xml.getAttributeValue(null, "type") == "note"
        telling.open(silent = note, block = shown.block, isLink = xml.name == "a")
        when (shown.special) {
            Special.Picture -> pass()
            Special.Stanza -> stanza(shown, telling)
            else -> inside(shown, telling)
        }
        telling.close()
        if (title) chapters.headingEnds()
    }

    private fun inside(shown: Shown, telling: Telling, unknown: () -> Unit = ::pass) {
        while (more()) {
            if (xml.eventType == XmlPullParser.TEXT) telling.text(xml.text)
            if (xml.eventType == XmlPullParser.START_TAG) {
                shown.inside()[xml.name]?.let { element(it, telling) } ?: unknown()
            }
        }
    }

    /** The page puts its lines at the end, each as text with a line break after it. */
    private fun stanza(shown: Shown, telling: Telling) {
        val lines = mutableListOf<String>()
        inside(shown, telling) { if (xml.name == "v") lines += words() else pass() }
        lines.forEach {
            telling.text(it)
            telling.open()
            telling.close()
        }
    }

    private fun words(): String = buildString {
        val depth = xml.depth
        while (more() || xml.depth > depth) {
            if (xml.eventType == XmlPullParser.TEXT) append(xml.text)
        }
    }

    private fun pass() = xml.pass()

    /** Goes on, and says whether the element goes on too. */
    private fun more(): Boolean = when (xml.next()) {
        XmlPullParser.END_TAG -> false
        XmlPullParser.END_DOCUMENT -> throw XmlPullParserException("cut short")
        else -> true
    }

    private companion object {
        const val Relaxed = "http://xmlpull.org/v1/doc/features.html#relaxed"
    }
}

/** Goes to the end of the element that has just started. */
internal fun XmlPullParser.pass() {
    val outside = depth
    while (next() != XmlPullParser.END_TAG || depth > outside) {
        if (eventType == XmlPullParser.END_DOCUMENT) return
    }
}
