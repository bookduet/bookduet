@file:Suppress("MagicNumber") // The numbers of the drawings.

package org.bookduet.app.world

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import kotlinx.serialization.json.Json
import mockwebserver3.MockResponse
import okhttp3.Headers.Companion.headersOf
import org.bookduet.app.DuetApplication
import org.bookduet.app.Walker
import org.bookduet.app.World
import org.bookduet.server.InfoSources
import org.bookduet.server.Library
import org.bookduet.server.LibraryChange
import org.bookduet.server.SourceChange
import org.bookduet.store.Connected
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.store.Saving
import org.bookduet.store.SavingState

private const val MB = 1_000_000L
private const val Books = "/books/api/v1"
private const val Shop = "/api/v1/bookduet/sources"
private const val Whole = "/api/v1/bookduet/library"

/** Answers [body] to what starts with "METHOD /path". What was said last goes first. */
fun World.answer(start: String, body: String, code: Int = 200, vararg headers: String) = network.add(0) { request ->
    MockResponse(code, headersOf(*headers), body).takeIf { "${request.method} ${request.target}".startsWith(start) }
}

/** The drawings' home server as it answers, with its two libraries. */
val HomeServerAnswers = World.Part {
    answer("GET $Books/server-identity", """{"product":"bookorbit"}""")
    answer(
        "POST $Books/auth/login",
        """{"accessToken":"access","refreshToken":"refresh","user":{"username":"reader"}}"""
    )
    answer("GET $Books/libraries", libraries("Books" to 187, "Read and listen" to 2))
    answer("POST $Books/libraries/", """{"items":[],"total":0}""")
    scores(World::class.java.getResource("/sources.json")!!.readText())
    wholeLibrary()
    network.add(0) { request ->
        if (request.method != "PUT" || listOf("$Shop/", Whole).none { request.target.startsWith("/books$it") }) null
        else MockResponse(code = 204).also {
            serverTold += request.target.substringAfterLast('/') to request.body?.utf8().orEmpty()
        }
    }
}

/** Our server is on its way through all its books, or not, as the reader said last. */
private fun World.wholeLibrary() = network.add(0) { request ->
    if (request.method != "GET" || request.target != "/books$Whole") return@add null
    val said = Json.decodeFromString<Library>(sample("library"))
    val told = serverTold.lastOrNull { it.first == "library" }?.let { Json.decodeFromString<LibraryChange>(it.second) }
    MockResponse(body = Json.encodeToString(said.copy(on = told?.on ?: said.on)))
}

/** Our server gets scores and shops from [sources], as the reader has changed them since. */
fun World.scores(sources: String) = network.add(0) { request ->
    if (request.method != "GET" || request.target != "/books$Shop") return@add null
    val changes = serverTold.groupBy({ it.first }, { Json.decodeFromString<SourceChange>(it.second) })
    val all = Json.decodeFromString<InfoSources>(sources).sources.map { source ->
        val told = changes[source.id].orEmpty()
        source.copy(
            on = told.mapNotNull { it.on }.lastOrNull() ?: source.on,
            signedIn = told.mapNotNull { it.token }.lastOrNull()?.isNotEmpty() ?: source.signedIn,
            lists = told.mapNotNull { it.lists }.lastOrNull() ?: source.lists
        )
    }
    MockResponse(body = Json.encodeToString(InfoSources(all)))
}

/** One more library there, which the reader has hidden. */
val HiddenLibrary = World.Part {
    answer("GET $Books/libraries", libraries("Books" to 189, "Read and listen" to 2, "Children" to 340))
    database.connections().setOptions(HomeServer.Id, "3")
}

private fun libraries(vararg all: Pair<String, Int>) = all.withIndex().joinToString(",", "[", "]") { (index, one) ->
    """{"id":${index + 1},"name":"${one.first}","bookCount":${one.second}}"""
}

/** The home server connected two minutes ago, and as many books as the drawings count. */
val HomeServerConnected = World.Part {
    val books = database.books()
    books.add(HomeServer.Id, more("server", 185), day(2))
    books.add(Phone.Id, more("phone", 210), day(1))
    val folders = listOf(
        "Books",
        "Download"
    ).joinToString { """{"address":"content://keeper/tree/$it","name":"$it"}""" }
    database.connections().setOptions(Phone.Id, """{"folders":[$folders]}""")
    database.connections().checked(Phone.Id, day(24, 21, 4), null)
    listOf("Ампир «В»", "Черный маг", "Книга server 1").forEach { saveOnPhone(it, "/files/$it") }
    database.connections().put(
        Connected(
            HomeServer.Id,
            "bookorbit",
            "Home server",
            "https://home.example:8444/books",
            "reader",
            addedAt = day(2),
            checkedAt = day(24, 21, 3)
        )
    )
    secrets.keep(HomeServer.Id, mapOf("access" to "access", "refresh" to "refresh"))
}

private fun more(name: String, count: Int) = (1..count).map {
    FoundBook("$name $it", "Книга $name $it", "Автор $it", listOf(FoundFile("epub", MB)))
}

/** The books of the drawing of downloads: one on its way, and 2.1 GB on the phone. */
val DrawnDownloads = World.Part {
    val books = database.books()
    val avalon = FoundBook("5", "The Guns of Avalon", "Roger Zelazny", listOf(FoundFile("epub", MB)))
    val long = FoundBook("6", "Властелин Колец", "Джон Р. Р. Толкин", listOf(FoundFile("m4b", 1697 * MB)))
    books.add(HomeServer.Id, listOf(avalon, long), day(2))
    saveOnPhone("The Guns of Avalon", "/files/avalon.epub")
    saveOnPhone("Властелин Колец", "/files/rings.m4b")
    val guard = books.copies(work("Белая гвардия")).first { it.format == "m4b" }
    database.savings().put(Saving(guard.id, SavingState.Running, 124 * MB, 310 * MB, day(24, 21)))
}

/** A Calibre server at every address, and nothing else. */
val CalibreAnswers = World.Part {
    listOf("", "/books").forEach { prefix ->
        answer("GET $prefix/ajax/library-info", """{"library_map":{"books":"Books"},"default_library":"books"}""")
        answer("GET $prefix/ajax/search", """{"total_num":0,"book_ids":[]}""")
    }
}

/** Calibre where the reader expects BookDuet. */
val AnotherServer = World.Part {
    with(CalibreAnswers) { add() }
    answer("GET $Books/server-identity", "", 404)
}

private const val AudioUser = """{"user":{"id":"1","username":"reader","accessToken":"access"}}"""

val AudiobookshelfAnswers = World.Part {
    answer("GET /audio/status", """{"app":"audiobookshelf"}""")
    answer("POST /audio/login", AudioUser)
    answer("GET /audio/auth/openid", "", 302, "Location", "https://id.example/sign-in")
    answer("GET /audio/auth/openid/callback", AudioUser)
}

val KomgaAnswers = World.Part {
    answer("GET /api/v2/users/me", """{"id":"1","email":"reader@home.example"}""")
    answer("GET /api/v1/libraries", "[]")
}

val CatalogueAnswers = World.Part {
    answer("GET /opds", """<feed xmlns="http://www.w3.org/2005/Atom"><title>Books</title></feed>""")
}

/** The reader signs in on the page that was opened, and the browser comes back to the app. */
fun browserComesBack(address: String) = World.Part {
    phone.inBrowser = { page ->
        // The server sends its state along; what the app made itself is in the page's own address.
        val state = Regex("[?&]state=([^&]+)").find(page)?.groupValues?.get(1)
            ?: secrets.kept["browser"]?.get("their.state").orEmpty()
        ApplicationProvider.getApplicationContext<DuetApplication>().graph.byBrowser.back.value =
            "$address?code=1&state=$state"
    }
}

/** The home server, with an OpenID provider to sign in at. */
val HomeServerBrowser = World.Part {
    val provider = """{"slug":"home","clientId":"books","enabled":true}"""
    answer("GET $Books/auth/login-options", """{"oidcProviders":[$provider]}""")
    answer(
        "POST $Books/auth/oidc/home/state",
        """{"state":"state","authorizationEndpoint":"https://id.example/sign-in"}"""
    )
    answer("POST $Books/auth/oidc/callback", """{"accessToken":"access","user":{"username":"reader"}}""")
}

/** Types [text] into the field [label]. */
fun Walker.type(code: String, label: String, text: String) {
    val field = find(code, Walker.has(label) and hasSetTextAction())
        ?: throw AssertionError("$code: \"$label\" isn't there, or isn't typed into")
    field.performTextReplacement(text)
    app.waitForIdle()
}
