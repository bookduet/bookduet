package org.bookduet.source.opds

import javax.xml.parsers.DocumentBuilderFactory
import okhttp3.HttpUrl
import org.bookduet.sources.Facts
import org.bookduet.sources.SourceProblem
import org.bookduet.store.FoundBook
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import org.xml.sax.SAXException

/** OPDS 1.2: Atom feeds. */
@Suppress("TooManyFunctions") // Most are one line that makes XML easier to ask.
internal object Atom {

    fun feed(text: String, at: HttpUrl): Feed {
        val root = root(text).takeIf { it.localName == "feed" } ?: throw SourceProblem.OtherServer(null)
        val links = root.links(at)
        val entries = root.all("entry").map { Entry(it, at) }
        val search = links.filter { it.rel == "search" }.sortedByDescending { "atom+xml" in it.type }.firstOrNull()
        val books = entries.mapNotNull { it.asBook() }
        return Feed(
            root.said("title").orEmpty(),
            books,
            books.isNotEmpty(),
            links.filter { it.rel.startsWith("http://opds-spec.org/sort/") }.mapNotNull { it.asStep(it.title) } +
                entries.mapNotNull { it.asStep() },
            links.find { it.rel == "next" }?.address,
            search?.run { Search(if (template) href else "${address ?: return@run null}", template) },
            root.said("totalResults")?.toIntOrNull()
        )
    }

    /** The template in an OpenSearch description, the page that says how a site is searched. */
    fun template(text: String, at: HttpUrl): String? {
        val urls = root(
            text
        ).all("Url").sortedBy { url -> Searches.indexOfFirst { it in url.getAttribute("type") }.mod(Last) }
        return urls.map { it.getAttribute("template") }.firstOrNull { it.isNotEmpty() }?.let { absolute(it, at) }
    }

    /** [href] from the start, with its places for words left as they are. */
    fun absolute(href: String, at: HttpUrl): String {
        val words = href.indexOf('{').takeIf { it >= 0 } ?: href.length
        return "${at.resolve(href.take(words)) ?: return href}" + href.drop(words)
    }

    private fun root(text: String): Element = try {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            isExpandEntityReferences = false
        }
        val builder = factory.newDocumentBuilder().apply {
            // Nothing a catalogue names is fetched while it is read.
            setEntityResolver { _, _ -> InputSource("".reader()) }
            setErrorHandler(null)
        }
        builder.parse(InputSource(text.trimStart().reader())).documentElement
    } catch (problem: SAXException) {
        throw SourceProblem.OtherServer(null, problem)
    }

    private class Link(element: Element, at: HttpUrl) {
        val rel: String = element.getAttribute("rel")
        val type: String = element.getAttribute("type").lowercase()
        val title: String = element.getAttribute("title")
        val template = '{' in element.getAttribute("href")
        val href = element.getAttribute("href").let { if (template) absolute(it, at) else it }
        val address = if (template) null else at.resolve(href)
        val bytes = element.getAttribute("length").toLongOrNull()
        val isFeed get() = "atom+xml" in type && "type=entry" !in type

        fun asStep(title: String) = address?.takeIf { isFeed || type.isEmpty() }?.let { Feed.Step(title, it, rel) }
    }

    private class Entry(private val element: Element, at: HttpUrl) {
        private val links = element.links(at)
        private val title = element.said("title").orEmpty()

        fun asBook(): FoundBook? {
            val offers = links.filter { Rel.isFree(it.rel) }.mapNotNull { link ->
                link.address?.let { Offer(formatOf(link.type, it) ?: return@mapNotNull null, it, link.bytes) }
            }
            val category = element.all("category").map { it.getAttribute("label").ifEmpty { it.getAttribute("term") } }
            return Said(
                element.said("id"),
                title,
                element.all("author").mapNotNull { it.said("name") },
                offers,
                text(element.one("summary") ?: element.one("content")),
                element.said("language"),
                Facts.year(element.said("issued") ?: element.said("date") ?: element.said("published")),
                category.filter { it.isNotBlank() },
                cover = links.filter { Rel.coverRank(it.rel) != null }.minByOrNull { Rel.coverRank(it.rel)!! }?.address
            ).asFound()
        }

        fun asStep(): Feed.Step? = if (links.any { it.rel.startsWith(Rel.Files) }) null else {
            links.filter { it.isFeed && it.rel !in Related }.firstNotNullOfOrNull { it.asStep(title) }
        }
    }

    private fun Element.links(at: HttpUrl) = all("link").map { Link(it, at) }

    private fun Element.children(): Sequence<Node> = generateSequence(firstChild) { it.nextSibling }

    private fun Element.all(name: String) =
        children().filterIsInstance<Element>().filter { it.localName == name }.toList()

    private fun Element.one(name: String) = all(name).firstOrNull()

    private fun Element.said(name: String) = one(name)?.textContent?.trim()?.ifEmpty { null }

    /** A description may be plain, HTML written as text, or XHTML. */
    private fun text(element: Element?): String? = when {
        element == null -> null
        element.children().any { it is Element } -> lines(element).lines().map { it.trim() }.filter { it.isNotEmpty() }
            .joinToString("\n").ifEmpty { null }
        else -> Facts.plain(element.textContent)
    }

    private fun lines(node: Element): String = node.children().joinToString("") {
        when {
            it !is Element -> it.nodeValue.orEmpty().replace(Regex("\\s+"), " ")
            it.localName in Blocks -> "${lines(it)}\n"
            else -> lines(it)
        }
    }

    private val Blocks = setOf("p", "div", "br", "li", "h1", "h2", "h3", "h4")
    private val Related = setOf("related", "self", "up", "start", "alternate")
    private val Searches = listOf("atom+xml", "opds+json")
    private const val Last = 9
}
