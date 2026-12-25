package org.bookduet.source.phone

import android.util.Xml
import java.io.InputStream
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException

/**
 * Reads [stream] as books are, not as they should be: an undeclared name isn't an error. A doctype is passed over, so
 * that a few lines in one can't become gigabytes.
 */
internal fun xmlOf(stream: InputStream, encoding: String? = null): XmlPullParser = Xml.newPullParser().apply {
    setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
    setFeature("http://xmlpull.org/v1/doc/features.html#relaxed", true)
    setInput(stream, encoding)
}

private const val MostText = 100_000

/** Goes to the start of each element, until the end or until [each] returns false. */
internal inline fun XmlPullParser.elements(each: XmlPullParser.() -> Boolean) {
    try {
        while (next() != XmlPullParser.END_DOCUMENT) {
            if (eventType == XmlPullParser.START_TAG && !each()) return
        }
    } catch (_: XmlPullParserException) {
        damaged()
    }
}

/** An attribute by its name, whatever stands before the colon. */
internal fun XmlPullParser.of(name: String): String? =
    (0 until attributeCount).firstOrNull { getAttributeName(it).substringAfter(':') == name }?.let(::getAttributeValue)

/** The text inside this element, and the parser at its end. Each of [apart] starts on a new line. */
internal fun XmlPullParser.textInside(apart: Set<String> = emptySet()): String {
    val start = depth
    val text = StringBuilder()
    while (next() != XmlPullParser.END_DOCUMENT && !(eventType == XmlPullParser.END_TAG && depth == start)) {
        // No one reads more, and it would have to fit into the phone's memory.
        if (text.length > MostText) continue
        if (eventType == XmlPullParser.TEXT) text.append(this.text)
        if (eventType == XmlPullParser.END_TAG && name in apart) text.append('\n')
    }
    return text.trim().toString()
}
