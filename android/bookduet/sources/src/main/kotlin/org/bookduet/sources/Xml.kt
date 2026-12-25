package org.bookduet.sources

import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import org.xml.sax.SAXException

/** An answer in XML, and short ways to ask it. Names are those without the prefix. */
object Xml {
    /** Throws [SourceProblem.OtherServer] for a page that is no XML, or whose first element isn't [name]. */
    fun root(text: String, name: String? = null): Element = try {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            isExpandEntityReferences = false
        }
        val builder = factory.newDocumentBuilder().apply {
            // Nothing an answer names is fetched while it is read.
            setEntityResolver { _, _ -> InputSource("".reader()) }
            setErrorHandler(null)
        }
        builder.parse(InputSource(text.trimStart().reader())).documentElement
            .also { if (name != null && it.localName != name) throw SourceProblem.OtherServer(null) }
    } catch (problem: SAXException) {
        throw SourceProblem.OtherServer(null, problem)
    }
}

fun Element.children(): Sequence<Node> = generateSequence(firstChild) { it.nextSibling }

fun Element.all(name: String): List<Element> =
    children().filterIsInstance<Element>().filter { it.localName == name }.toList()

fun Element.one(name: String): Element? = all(name).firstOrNull()

fun Element.said(name: String): String? = one(name)?.textContent?.trim()?.ifEmpty { null }
