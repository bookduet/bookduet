@file:Suppress("MagicNumber") // The numbers of the drawings.

package org.bookduet.app.world

import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import org.bookduet.app.World
import org.bookduet.store.Connected
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.bookduet.store.Reading

/** The two sources of the drawings. */
object Phone { const val Id = "phone" }

object HomeServer { const val Id = "home" }

private val London = ZoneId.of("Europe/London")

/** A time in the drawings' December, or another month of 2026, in milliseconds since 1970. */
fun day(day: Int, hour: Int = 20, minute: Int = 0, month: Int = 12): Long =
    LocalDateTime.of(2026, month, day, hour, minute).atZone(London).toInstant().toEpochMilli()

/** The number a book of the drawings has in the phone's database. */
suspend fun World.work(title: String): Long =
    database.books().search(title).firstOrNull { it.title == title }?.id ?: error("$title isn't in this world")

/** Puts what [change] makes of it over the reading of [title]. */
suspend fun World.reading(title: String, change: (Reading) -> Reading) {
    val work = work(title)
    val reading = change(database.readings().of(work).first() ?: Reading(work))
    database.readings().put(reading)
    reading.openedAt?.let { database.books().setOpened(work, it) }
}

/**
 * The books that the drawings name, in both sources, with their scores and how far the reader is. An area that needs
 * more adds a part of its own after this one, in its own file.
 */
val DrawnLibrary = World.Part {
    connect()
    val books = database.books()
    books.add(Phone.Id, OnPhone, day(1))
    books.add(HomeServer.Id, OnServer, day(2))
    saveOnPhone("Жизнь Пи", "/files/pi.m4b")
    DrawnScores.forEach { (title, score) -> books.setScore(work(title), score.first, score.second) }
    reading("Белая гвардия") { it.copy(fraction = 0.02, startedAt = day(23), openedAt = day(24, 20)) }
    database.places().put(
        Place(
            work("Белая гвардия"),
            Place.ThisDevice,
            PlaceKind.Text,
            0.02,
            "epubcfi(/6/2)",
            page = 7,
            chapter = "Глава 1",
            seenAt = day(24, 20)
        )
    )
    reading("Жизнь Пи") { it.copy(fraction = 0.34, startedAt = day(12), openedAt = day(24, 19)) }
    reading("Nine Princes in Amber") {
        it.copy(fraction = 1.0, startedAt = day(8), openedAt = day(14), finishedAt = day(14), stars = 5)
    }
}

/** The only book the reader has finished there is unread again. */
val NothingRead = World.Part { reading("Nine Princes in Amber") { Reading(it.work) } }

/** Only the two sources, without a book. */
val DrawnSources = World.Part { connect() }

private suspend fun World.connect() {
    database.connections().put(Connected(Phone.Id, "phone", "This phone", addedAt = day(1), checkedAt = day(24)))
    database.connections().put(
        Connected(
            HomeServer.Id,
            "bookorbit",
            "Home server",
            server.url("/").toString(),
            "reader",
            addedAt = day(2),
            checkedAt = day(24)
        )
    )
}

/** As if [title] had been downloaded to [path]. */
suspend fun World.saveOnPhone(title: String, path: String) {
    val copy = database.books().copies(work(title)).first { it.source == HomeServer.Id }
    database.books().setSaved(copy.id, path)
}

private fun phone(name: String, format: String, bytes: Long, pages: Int? = null) =
    listOf(FoundFile(format, bytes, pages = pages, saved = "/books/$name.$format"))

private const val Zelazny = "Roger Zelazny"
private const val Amber = "Chronicles of Amber"
private const val Bulgakov = "Михаил Булгаков"
private const val Pelevin = "Виктор Пелевин"
private const val MB = 1_000_000L

private fun book(key: String, title: String, author: String, files: List<FoundFile>) =
    FoundBook(key, title, author, files, language = if (title.first() in 'A'..'Z') "en" else "ru", cover = null)

private val OnPhone = listOf(
    book("guard.fb2", "Белая гвардия", Bulgakov, phone("guard", "fb2", 2 * MB, 312)).copy(pages = 312, year = 1925),
    book("princes.epub", "Nine Princes in Amber", Zelazny, phone("princes", "epub", MB, 175))
        .copy(series = Amber, seriesNumber = 1.0, pages = 175, year = 1970),
    book("avalon.epub", "The Guns of Avalon", Zelazny, phone("avalon", "epub", MB, 223))
        .copy(series = Amber, seriesNumber = 2.0, pages = 223, year = 1972),
    book("anan.fb2", "Ананасная вода", Pelevin, phone("anan", "fb2", MB, 352)).copy(pages = 352, year = 2010)
)

private val OnServer = listOf(
    book(
        "1",
        "Белая гвардия",
        Bulgakov,
        listOf(
            FoundFile("epub", 3 * MB, pages = 312, edition = "2016"),
            FoundFile("m4b", 310 * MB, narrator = "Алексей Борзунов", minutes = 760)
        )
    ).copy(minutes = 760),
    book("2", "Жизнь Пи", "Янн Мартел", listOf(FoundFile("m4b", 402 * MB, "Илья Прудовский", minutes = 680)))
        .copy(minutes = 680, year = 2001),
    book("3", "Ампир «В»", Pelevin, listOf(FoundFile("epub", MB, pages = 416))).copy(pages = 416, year = 2006),
    book("4", "Черный маг", Bulgakov, listOf(FoundFile("fb2", MB, pages = 180))).copy(pages = 180, year = 1929)
)

/** By title: what readers think, and how many. */
internal val DrawnScores = mapOf(
    "Белая гвардия" to (4.3 to 48_000),
    "Жизнь Пи" to (4.2 to 1_600_000),
    "The Guns of Avalon" to (4.3 to 62_000),
    "Nine Princes in Amber" to (4.2 to 90_000),
    "Ампир «В»" to (4.0 to 44_000),
    "Ананасная вода" to (4.1 to 31_000),
    "Черный маг" to (4.1 to 9_000)
)
