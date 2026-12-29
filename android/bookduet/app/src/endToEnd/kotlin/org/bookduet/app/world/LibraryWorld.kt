@file:Suppress("MagicNumber") // The numbers of the drawings.

package org.bookduet.app.world

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlin.time.Duration.Companion.days
import kotlinx.serialization.json.Json
import mockwebserver3.MockResponse
import org.bookduet.app.World
import org.bookduet.server.AuthorBooks
import org.bookduet.server.BookName
import org.bookduet.server.KnownBook
import org.bookduet.server.Offer
import org.bookduet.server.Offers
import org.bookduet.server.OffersAsked
import org.bookduet.server.Rights
import org.bookduet.store.Answer
import org.bookduet.store.BookList
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.store.Listed
import org.bookduet.store.Other
import org.bookduet.store.PlaceKind
import org.bookduet.store.Reading
import org.bookduet.store.Scored
import org.bookduet.store.Setting
import org.bookduet.store.Sitting

// What Home, the library and the page of a book need beside the drawings' few books.

private const val Pelevin = "Виктор Пелевин"
private const val MB = 1_000_000L

/** What our server answered the last time it was asked. */
private suspend fun World.told(question: String, body: String) = database.answers().put(Answer(question, body, day(24)))

/** [count] books nobody draws, to make a number come out. */
private fun many(
    count: Int,
    name: String = "Том",
    author: String = "Разные авторы",
    change: (FoundBook, Int) -> FoundBook
) = List(count) { index ->
    val title = "$name ${index + 1}"
    change(FoundBook("$name-$index", title, author, listOf(FoundFile("epub", MB)), language = "ru"), index)
}

/** What the books are about, "Жизнь Пи" as text too, opened last. */
val ReadLately = World.Part {
    val guard = FoundBook(
        "1",
        "Белая гвардия",
        "Михаил Булгаков",
        listOf(
            FoundFile("epub", 3 * MB, pages = 312, edition = "2016"),
            FoundFile("m4b", 310 * MB, narrator = "Алексей Борзунов", minutes = 760)
        ),
        about = "Киев, зима 1918 года. Семья Турбиных пытается сохранить дом, пока вокруг рушится прежний мир.",
        genres = listOf("Классика", "Исторический роман")
    )
    val pi = FoundBook(
        "2",
        "Жизнь Пи",
        "Янн Мартел",
        listOf(FoundFile("m4b", 402 * MB, "Илья Прудовский", minutes = 680), FoundFile("epub", MB, pages = 416)),
        genres = listOf("magical realism"),
        language = "ru",
        minutes = 680
    )
    val ampir = FoundBook(
        "3",
        "Ампир «В»",
        Pelevin,
        listOf(FoundFile("epub", MB, pages = 416)),
        genres = listOf("Исторический роман"),
        language = "ru",
        year = 2006
    )
    val anan = FoundBook(
        "5",
        "Ананасная вода",
        Pelevin,
        listOf(FoundFile("epub", MB)),
        genres = listOf("Исторический роман", "magical realism"),
        language = "ru"
    )
    database.books().add(HomeServer.Id, listOf(guard, pi, ampir, anan), day(2))
    reading("Жизнь Пи") { it.copy(openedAt = day(24, 21)) }
}

/** 2 h 10 min on five of the last seven days, and the 9th book of the year. */
val WeekAtHome = World.Part {
    listOf(18, 20, 21, 23, 24).forEach { day ->
        val from = day(day, 18)
        database.sittings().put(Sitting("at home $day", work("Жизнь Пи"), PlaceKind.Audio, from, from, 26 * 60_000L))
    }
    database.books().add(HomeServer.Id, many(8) { book, _ -> book }, day(1))
    List(8) { "Том ${it + 1}" }.forEach { title -> reading(title) { it.copy(fraction = 1.0, finishedAt = day(3)) } }
}

/** Ампир «В» is open, and Белая гвардия not yet. */
val AmpirIsOpen = World.Part {
    reading("Белая гвардия") { it.copy(fraction = 0.0) }
    reading("Ампир «В»") { it.copy(fraction = 0.1, openedAt = day(24, 18)) }
}

/** It came to the server long after the rest. */
val AcademyCame = World.Part {
    val academy = FoundBook("academy", "The Academy", "Nathan Hystad", listOf(FoundFile("epub", MB)), language = "en")
    database.books().add(HomeServer.Id, listOf(academy), day(20))
}

/** Nothing was opened on this phone. The reader finished "Жизнь Пи" elsewhere, last year. */
val FirstDay = World.Part {
    listOf("Белая гвардия", "Nine Princes in Amber").forEach { title -> reading(title) { Reading(it.work) } }
    reading("Жизнь Пи") { Reading(it.work, fraction = 1.0, finishedAt = day(1) - 365.days.inWholeMilliseconds) }
    database.openHelper.writableDatabase.execSQL("UPDATE works SET openedAt = NULL")
}

/** Without a connection, and with a few more books on the phone. */
val InFlight = World.Part {
    offline = true
    phone.online.value = false
    saveOnPhone("Ампир «В»", "/files/ampir.epub")
}

val FourHundredBooks = World.Part { database.books().add(HomeServer.Id, many(396) { book, _ -> book }, day(1)) }

/** 312 of them have a rating, by which they are sorted. */
val RatedBooks = World.Part {
    val (unrated, rated) = database.books().names(after = 0, limit = 500).partition { it.score == null }
    database.books().setScores(unrated.take(312 - rated.size).map { Scored(it.id, 3.9, 50, at = clock.millis()) })
    database.settings().put(Setting("library.shown", "Score"))
}

/** All who know books were asked, and nobody has rated this one. */
val NobodyRated = World.Part { database.books().setScore(work("Черный маг"), null, 0, at = clock.millis()) }

/** A book from a file, opened last, that nobody has rated: our server says who was asked. */
val UnratedAcademy = World.Part {
    val academy = FoundBook("academy", "The Academy", "Nathan Hystad", listOf(FoundFile("epub", MB)), language = "en")
    database.books().add(HomeServer.Id, listOf(academy), day(2))
    saveOnPhone("The Academy", "/files/academy.epub")
    reading("The Academy") { it.copy(openedAt = day(24, 22)) }
    database.books().setScore(work("The Academy"), null, 0, at = clock.millis())
    val said = sample("sites").replace(Regex("\"at\": \\d+"), "\"at\": ${clock.millis()}")
    network.add(0) { request ->
        val isAbout = request.target.endsWith("/bookduet/score") && "The Academy" in request.body!!.utf8()
        MockResponse(code = 404).takeIf { isAbout }
    }
    // Where a shop has a recording, the page says so instead of naming the voice.
    network.add(0) { request ->
        val isAbout = request.target.endsWith("/bookduet/offers") && "The Academy" in request.body!!.utf8()
        MockResponse(body = Json.encodeToString(Offers(emptyList(), emptyList()))).takeIf { isAbout }
    }
    network.add(0) { request ->
        if (!request.target.endsWith("/bookduet/sites")) return@add null
        serverTold += "sites" to request.body!!.utf8()
        MockResponse(body = said)
    }
}

/** Two books that take 640 MB, one of them with audio. */
val LargeBooks = World.Part {
    val avalon = FoundBook("a", "The Guns of Avalon", "Roger Zelazny", listOf(FoundFile("m4b", 639 * MB)))
    database.books().add(HomeServer.Id, listOf(avalon), day(2))
}

/** Three series, and what our server knows of one of them. */
val ThreeSeries = World.Part {
    val watches = many(6, "Дозор", "Сергей Лукьяненко") { book, index ->
        book.copy(series = "Дозоры", seriesNumber = index + 1.0)
    }
    val discworld = many(41, "Discworld novel", "Terry Pratchett") { book, index ->
        book.copy(series = "Discworld", seriesNumber = index + 1.0, language = "en")
    }
    database.books().add(HomeServer.Id, watches + discworld, day(1))
    (watches.take(3) + discworld.take(12)).forEach { book ->
        reading(book.title) { it.copy(fraction = 1.0, finishedAt = day(1)) }
    }
    told("series?name=Chronicles of Amber&author=Roger Zelazny", sample("series"))
}

/** Two more books by one author, and what our server knows of another. */
val FourAuthors = World.Part {
    val more = listOf("Мастер и Маргарита", "Собачье сердце").map {
        FoundBook(it, it, "Михаил Булгаков", listOf(FoundFile("epub", MB)), language = "ru")
    }
    database.books().add(HomeServer.Id, more, day(1))
    val known = Json.decodeFromString<AuthorBooks>(sample("author"))
    val rest = List(42 - known.books.size) { KnownBook("r$it", "Рассказ $it", Pelevin, language = "ru") }
    told("author?name=$Pelevin", Json.encodeToString(known.copy(books = known.books + rest)))
}

/** "Want to read" with a book of each kind, and one the reader made. */
val TwoLists = World.Part {
    val wanted = database.lists().make(BookList(name = "", wanted = true, madeAt = 1))
    val holiday = database.lists().make(BookList(name = "Summer holiday", madeAt = 2))
    val books = listOf(
        "Белая гвардия",
        "Жизнь Пи",
        "Ампир «В»",
        "Ананасная вода",
        "Черный маг",
        "The Guns of Avalon",
        "Nine Princes in Amber"
    ).map { work(it) }
    val others = List(4) {
        database.others().remember(Other(key = "other $it", title = "Other $it", author = "Someone"))
    }
    database.lists().put(books.map { Listed(list = wanted, work = it, addedAt = 3) })
    database.lists().put(others.map { Listed(list = wanted, other = it, addedAt = 3) })
    // Not the first one: the drawing of B12 has it off this list.
    database.lists().put(books.drop(1).map { Listed(list = holiday, work = it, addedAt = 3) })
}

val Refused161 = World.Part {
    val books = many(161, "Сказка") { book, _ -> book }
    database.books().add(HomeServer.Id, books, day(1))
    books.forEach { book -> reading(book.title) { Reading(it.work, notMyTaste = true) } }
}

/** A copy of "Белая гвардия" that came from the server, and a look at other devices two minutes ago. */
val GuardFetched = World.Part {
    val folder = ApplicationProvider.getApplicationContext<Context>().filesDir.resolve("books").apply { mkdirs() }
    saveOnPhone("Белая гвардия", File(folder, "guard.epub").apply { writeText("a book") }.path)
    database.answers().put(Answer("devices?${work("Белая гвардия")}", "", day(24, 21, 3)))
}

/** Editions that shops have, in the country the reader chose. */
val GuardInShops = World.Part {
    val country = "NZ"
    database.settings().put(Setting("country", country))
    val asked = OffersAsked(BookName("Белая гвардия", "Михаил Булгаков", language = "ru"), country)
    fun offer(name: String, title: String? = null, narrator: String? = null, minutes: Int? = null) = Offer(
        name,
        name,
        "https://example.org/",
        rights = Rights.Kept,
        title = title,
        narrator = narrator,
        minutes = minutes
    )
    val offers = Offers(
        listOf(offer("Kobo UK", title = "The White Guard, English"), offer("Kobo")),
        listOf(offer("Litres", narrator = "Second narrator", minutes = 665))
    )
    told("offers??${Json.encodeToString(asked)}", Json.encodeToString(offers))
}

/** Eleven hours and twenty minutes with "Жизнь Пи". */
val PiHeard = World.Part {
    reading("Жизнь Пи") { it.copy(startedAt = day(12)) }
    database.sittings().put(
        Sitting("pi", work("Жизнь Пи"), PlaceKind.Audio, day(12), day(24), millis = 680 * 60_000L)
    )
}
