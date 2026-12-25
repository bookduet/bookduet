package org.bookduet.source.opds

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import okhttp3.Headers.Companion.headersOf
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.bookduet.sources.Opened
import org.bookduet.sources.SourceKind.Way
import org.bookduet.sources.SourceProblem
import org.bookduet.store.Connected
import org.bookduet.store.Copy
import org.bookduet.testing.KindTest
import org.bookduet.testing.Recorded
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test

class OpdsTest : KindTest() {

    override val kind by lazy { OpdsKind(http, database.connections()) }
    @get:Rule
    val another = Recorded()
    private val origin get() = server.server.url("").toString().trimEnd('/')
    private val opds get() = "$origin/opds"

    private fun file(name: String) = recorded(name).replace("ORIGIN", origin)

    private fun calibre() {
        server.answer("GET /opds", file("root.xml"))
        server.answer("GET /opds/navcatalog/", file("titles.xml"))
        server.answer("GET /opds/search/", file("titles.xml"))
    }

    private fun entry(id: Int) = """<entry><id>urn:$id</id><title>Книга $id</title>
        <link rel="http://opds-spec.org/acquisition" type="application/epub+zip" href="/get/$id"/></entry>"""

    @Test
    fun `a catalogue is found where it is, or where most servers have it`() {
        calibre()
        assertThat(connect(to = opds).name).isEqualTo("calibre Library")
        assertThat(connect(to = origin).address).isEqualTo(opds)
        val withKey = connect(to = "$opds?key=abc", user = null)
        assertThat(withKey.address).isEqualTo(opds)
        assertThat(withKey.secrets["query"]).isEqualTo("key=abc")
        assertThat(runBlocking { kind.isAt(opds) }).isTrue()
        server.answer("GET /opds", "", 401, "WWW-Authenticate", "Basic realm=\"books\"")
        assertThrows(SourceProblem.WrongLogin::class.java) { connect(to = opds) }
    }

    @Test
    fun `a small catalogue is read whole`() = runBlocking<Unit> {
        calibre()
        val source = open(to = opds)
        val books = source.all()
        assertThat(source.catalogue).isNull()
        val guard = books.first { it.title == "Белая гвардия" }
        assertThat(guard.author to guard.year).isEqualTo("Михаил Булгаков" to 1925)
        assertThat(guard.about).isEqualTo("Киев, 1918.")
        assertThat(guard.genres).containsExactly("Классика", "Роман").inOrder()
        assertThat(guard.series to guard.seriesNumber).isEqualTo("Булгаков" to 2.0)
        assertThat(guard.files.map { it.format to it.bytes }).containsExactly("epub" to 149_500L, "fb2" to 217_040L)
        assertThat(guard.cover).isEqualTo("$origin/get/cover/1/lib1")
        val opened = source.open(Copy(work = 1, source = Id, key = guard.key, format = "fb2")) as Opened.There
        assertThat("${opened.address}").isEqualTo("$origin/get/fb2/1/lib1")
    }

    @Test
    fun `pages follow each other, and lists lead to lists`() = runBlocking<Unit> {
        fun list(name: String) =
            """<entry><title>$name</title><link type="application/atom+xml" href="$name"/></entry>"""
        server.answer("GET /opds/", "<feed>${list("a")}${list("b")}</feed>".asAtom())
        server.answer("GET /opds/a", "<feed><link rel=\"next\" href=\"/opds/a2\"/>${entry(1)}</feed>".asAtom())
        server.answer("GET /opds/a2", "<feed>${entry(2)}</feed>".asAtom())
        server.answer("GET /opds/b", "<feed>${entry(2)}${entry(3)}${list("a")}</feed>".asAtom())
        assertThat(open(to = "$opds/start").all().map { it.title }).containsExactly("Книга 1", "Книга 2", "Книга 3")
    }

    @Test
    fun `a list on another server is read without the login`() = runBlocking<Unit> {
        val login = """Basic realm="books""""
        server.answerWith { request ->
            if (request.headers["Authorization"] == null) MockResponse(401, headersOf("WWW-Authenticate", login))
            else MockResponse(
                body = """<feed><link rel="next" href="${another.server.url("/more")}"/>${entry(1)}</feed>""".asAtom()
            )
        }
        another.answer("GET /more", "<feed>${entry(2)}</feed>".asAtom())
        val seen = mutableListOf<String?>()
        another.answerWith { request ->
            seen += request.headers["Authorization"]
            null
        }
        assertThat(open(to = opds).all().map { it.title }).containsExactly("Книга 1", "Книга 2")
        assertThat(seen).containsExactly(null)
    }

    /** As `Reach` does: the server is asked at its address at home, and what it is signed for is the usual one. */
    @Test
    fun `a search at home is asked with the login too, whatever the catalogue calls itself`() = runBlocking<Unit> {
        val atHome = server.server.url("/")
        val moved = http.newBuilder().addInterceptor { chain ->
            val home = chain.request().url.newBuilder().host(atHome.host).port(atHome.port).build()
            chain.proceed(chain.request().newBuilder().url(home).build())
        }.build()
        val login = """Basic realm="books""""
        val how = """<link rel="search" type="application/opensearchdescription+xml" href="${atHome}opds/how"/>"""
        server.answer("GET /opds", "<feed>$how</feed>".asAtom())
        server.answer(
            "GET /opds/how",
            """<OpenSearchDescription xmlns="http://a9.com/-/spec/opensearch/1.1/">
                <Url type="application/atom+xml" template="${atHome}opds/find/{searchTerms}"/>
                </OpenSearchDescription>"""
        )
        server.answer("GET /opds/find/Dune", "<feed>${entry(1)}</feed>".asAtom())
        server.answerWith { request ->
            if (request.headers["Authorization"] != null) null
            else MockResponse(401, headersOf("WWW-Authenticate", login))
        }
        val usual = Connected(Id, kind.id, "Books", "http://books.example/opds", "reader", "large", addedAt = 1)
        val source = OpdsKind(moved, database.connections()).open(usual, mapOf("password" to "secret"))
        assertThat(source.catalogue!!.find("Dune").map { it.title }).containsExactly("Книга 1")
    }

    private fun String.asAtom() = replaceFirst("<feed", "<feed xmlns=\"http://www.w3.org/2005/Atom\"")

    @Test
    fun `a very large catalogue is only searched`() = runBlocking<Unit> {
        server.answerWith { request ->
            val page = request.url.queryParameter("page")?.toInt() ?: 1
            val books = (1..50).joinToString("") { entry(page * 50 + it) }
            val search = """<link rel="search" type="application/opensearchdescription+xml" href="/opds/how"/>"""
            MockResponse(
                200,
                body = "<feed>$search<link rel='next' href='/opds?page=${page + 1}'/>$books</feed>".asAtom()
            )
        }
        server.answer("GET /opds/how", file("search.xml"))
        server.answer("GET /opds/v1.2/series?search=", "<feed>${entry(7)}</feed>".asAtom())
        val source = open(to = opds)
        assertThat(source.catalogue).isNull()
        assertThat(source.all()).isEmpty()
        assertThat(source.catalogue).isNotNull()
        val connected = database.connections().all().first().single()
        val again = kind.open(connected, emptyMap())
        val before = server.asked.size
        assertThat(again.all()).isEmpty()
        assertThat(server.asked).hasSize(before)
        assertThat(again.catalogue!!.find("Война и мир").map { it.title }).containsExactly("Книга 7")
        assertThat(server.asked.last()).endsWith("?search=%D0%92%D0%BE%D0%B9%D0%BD%D0%B0%20%D0%B8%20%D0%BC%D0%B8%D1%80")
        assertThat(again.catalogue!!.find("", limit = 60)).hasSize(60)
        assertThat(again.catalogue!!.find("", audio = true, limit = 0)).isEmpty()
    }

    @Test
    fun `the second version is read too`() = runBlocking<Unit> {
        server.answer("GET /opds", file("root.json"))
        server.answer("GET /opds/v2/search?query=Tiny", file("found.json"))
        val at = opds.toHttpUrl()
        val feed = Publications.feed(file("root.json"), at)
        assertThat(feed.isList).isFalse()
        assertThat(feed.lists.map { it.title }).containsAtLeast("Browse", "Keep Reading")
        assertThat(feed.books.first().title).isEqualTo("Белая гвардия")
        val found = (kind.open(connected("large"), emptyMap())).catalogue!!.find("Tiny")
        assertThat(found.single().title).isEqualTo("Tiny 001")
        assertThat(found.single().pages).isEqualTo(5)
        assertThat(found.single().series to found.single().seriesNumber).isEqualTo("Tiny" to 1.0)
        assertThat(found.single().files.single().format).isEqualTo("cbz")
    }

    private fun connected(options: String) = Connected(Id, kind.id, "Books", opds, options = options, addedAt = 1)

    @Test
    fun `the words of a search go where the catalogue wants them`() {
        assertThat(
            Opds.fill("/s?q={searchTerms}&p={startPage?}&l={language?}", "а b")
        ).isEqualTo("/s?q=%D0%B0%20b&p=1&l=")
        assertThat(Opds.fill("/s{?query,author}", "x")).isEqualTo("/s?query=x")
        assertThat(formatOf("application/fb2+zip")).isEqualTo("fb2")
        assertThat(Opds.fill("/s/{query}?a=1", "x")).isEqualTo("/s/x?a=1")
        assertThat(formatOf("application/zip", "$opds/Tiny.cbz".toHttpUrl())).isEqualTo("cbz")
        assertThat(formatOf("application/zip", "$opds/книга.fb2.zip".toHttpUrl())).isEqualTo("fb2")
        assertThat(formatOf("application/vnd.adobe.adept+xml")).isNull()
    }

    @Test
    fun `an empty catalogue is no problem`() {
        server.answer("GET /opds", "<feed><title>Empty</title></feed>".asAtom())
        assertThat(open(Way.Password, opds).all()).isEmpty()
    }
}
