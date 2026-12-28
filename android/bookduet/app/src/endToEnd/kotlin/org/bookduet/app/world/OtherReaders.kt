@file:Suppress("MagicNumber") // The numbers of the drawings.

package org.bookduet.app.world

import java.net.URLEncoder
import kotlinx.serialization.json.Json
import mockwebserver3.MockResponse
import org.bookduet.app.World
import org.bookduet.server.BookList
import org.bookduet.server.KnownBook
import org.bookduet.server.ScoreOf
import org.bookduet.server.Scores
import org.bookduet.server.ScoresAsked
import org.bookduet.sources.SavingRules
import org.bookduet.store.BookList as OwnList
import org.bookduet.store.Listed
import org.bookduet.store.Other
import org.bookduet.store.Setting
import org.bookduet.store.Taste
import org.bookduet.store.TasteKind

private const val Ours = "/api/v1/bookduet"

/** An answer of our server, as docs/bookduet/api has it. */
internal fun sample(name: String) = checkNotNull(World::class.java.getResource("/$name.json")).readText()

/** Our server with what other readers think, as docs/bookduet/api has it. */
val OtherReaders = World.Part {
    // The last one that fits a question answers it, so the longer names come later.
    listOf("best", "search", "bestsellers", "author", "authors")
        .forEach { answer("GET $Ours/$it", sample(it)) }
    listOf("score", "offers", "suggestions", "about").forEach { answer("POST $Ours/$it", sample(it)) }
    answer("GET $Ours/search?text=${URLEncoder.encode("пилевен", "UTF-8")}", sample("search.nothing"))
    // The drawing of the filter has one more of the rating sites on.
    val sites = Json.parseToJsonElement(sample("sources")).toString()
    answer(
        "GET $Ours/sources",
        sites.replace(
            """"name":"LiveLib","kind":"Ratings","on":false""",
            """"name":"LiveLib","kind":"Ratings","on":true"""
        )
    )
    network.add(0) { request ->
        if (request.target != "$Ours/scores") return@add null
        val asked = Json.decodeFromString<ScoresAsked>(request.body!!.utf8())
        val scores = asked.books.map { Known[it.title] ?: drawn(it.title) }
        MockResponse(body = Json.encodeToString(Scores(scores, settled = scores.indices.toList())))
    }
}

/** All 214 of the best list, a page at a time. */
val LongBestList = World.Part {
    val all = List(214) { KnownBook("long$it", "Long list ${it + 1}", "Someone", score = 4.0, ratings = 5_000 - it) }
    network.add(0) { request ->
        if (!request.target.startsWith("$Ours/best?")) return@add null
        val skip = request.url.queryParameter("skip")?.toInt() ?: 0
        val list = BookList("loved", "fantasy", all.drop(skip).take(50), count = all.size)
        MockResponse(body = Json.encodeToString(list))
    }
}

/** Downloads don't wait for Wi-Fi. */
val AnyNetwork = World.Part { database.settings().put(Setting(SavingRules.WifiOnly, "false")) }

/** The books of the drawn library have their scores from it: it must not say later that nobody rated them. */
private fun drawn(title: String) = DrawnScores[title]?.let { (score, ratings) -> ScoreOf(title, score, ratings) }

private val Known = mapOf(
    "Alice in Wonderland" to ScoreOf("w20", 4.1, 420_000),
    "The Courts of Chaos" to ScoreOf("w7", 4.2, 49_000),
    "Loved by a few" to ScoreOf("w21", 4.6, 90),
    "Loved by all" to ScoreOf("w22", 4.3, 52_000)
)

/** Likes fantasy, and has read "Жизнь Пи" and two books of an author with more to read. */
val ReadsBulgakov = World.Part {
    database.tastes().put(Taste(kind = TasteKind.Genre, name = "Fantasy", liked = true))
    listOf("Мастер и Маргарита", "Собачье сердце").forEach { title ->
        reading(title) { it.copy(fraction = 1.0, finishedAt = day(1), stars = 5) }
    }
    reading("Жизнь Пи") { it.copy(fraction = 1.0, finishedAt = day(24)) }
}

/** A book that isn't in the library is on the list of what the reader wants to read. */
val WantsCourts = World.Part {
    val lists = database.lists()
    val wanted = lists.wanted() ?: lists.make(OwnList(name = "", wanted = true, madeAt = day(1)))
    val courts = Other(key = "w7", title = "The Courts of Chaos", author = "Roger Zelazny", language = "en")
    lists.put(listOf(Listed(list = wanted, other = database.others().remember(courts), addedAt = day(3))))
}
