@file:Suppress("MagicNumber") // The numbers of the drawings.

package org.bookduet.app.world

import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt
import org.bookduet.app.World
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.store.Mark
import org.bookduet.store.MarkKind
import org.bookduet.store.PlaceKind
import org.bookduet.store.PlaceKind.Audio
import org.bookduet.store.PlaceKind.Text
import org.bookduet.store.Sitting

/*
 * Three years of reading that add up to the numbers of the drawings F1 to F13. Goes after DrawnLibrary.
 *
 * Minutes of 2026, 74 h read and 122 h heard:
 *   Fantasy   4,320 = 5 by Zelazny of 432, Nine Princes 300, a series 3 x 500, another 360
 *   Классика  2,940 = Белая гвардия 15, Emma 660, 1,020 and 1,245
 *   Проза     2,160 = Ананасная вода 360, Жизнь Пи 235, 1,565
 *   Other     2,340 = 1,200 and 1,140
 * Before that 214 h read and 292 h heard: Pratchett 12 x 8 h, Лукьяненко 3 x 10 h, 29 others 380 h.
 */

val ReadingYears = World.Part {
    val books = database.books()
    books.add(HomeServer.Id, This2026.map { it.found } + Emma + Before + Discworld + Watches, day(1, month = 1))
    genre("Nine Princes in Amber", "Fantasy")
    genre("Белая гвардия", "Классика")
    genre("Ананасная вода", "Проза")
    genre("Жизнь Пи", "Проза")
    This2026.forEach { read(it) }
    december()
    earlierYears()
    reading("Жизнь Пи") { it.copy(startedAt = day(15, 20), stars = 5) }
    reading("Белая гвардия") { it.copy(stars = 5) }
    reading("The Guns of Avalon") { it.copy(stars = 5, openedAt = day(2)) }
    reading("Ананасная вода") {
        it.copy(fraction = 1.0, startedAt = day(13), openedAt = day(18, 21), finishedAt = day(18, 21), stars = 4)
    }
}

/** 38 of them. */
val DrawnNotes = World.Part {
    val guard = work("Белая гвардия")
    val quotes = listOf(
        "Но дни и в мирные и в кровавые годы летят как стрела…" to null,
        "звезда пастушеская — вечерняя Венера" to "ask grandfather about this."
    )
    quotes.forEachIndexed { index, (text, note) ->
        database.marks().put(
            Mark(
                "guard $index", guard, MarkKind.Highlight, at = "epubcfi(/6/2!/4/$index)",
                fraction =
                    0.01 + index * 0.01,
                text = text, note = note, chapter = "Глава 1", page = 5, madeAt = day(24, 20)
            )
        )
    }
    val fiveHours = (5 * 3600 + 12 * 60 + 40) * 1_000
    database.marks().put(
        Mark(
            "pi",
            work("Жизнь Пи"),
            MarkKind.Bookmark,
            inAudio = true,
            at = "$fiveHours",
            fraction = 0.34,
            chapter = "Глава 31",
            madeAt = day(23)
        )
    )
    repeat(35) {
        val work = work(listOf("Ампир «В»", "Черный маг", "Emma")[it % 3])
        database.marks().put(
            Mark(
                "old $it",
                work,
                MarkKind.Highlight,
                at = "epubcfi(/6/$it)",
                fraction = it / 35.0,
                text = "Note number $it",
                page = it + 1,
                madeAt = day(1 + it % 28, month = 10)
            )
        )
    }
}

/** A book of 2026 and the days of its month it was read on, [minutes] in all. */
private class Read(
    val found: FoundBook,
    val kind: PlaceKind,
    val month: Int,
    val minutes: Int,
    val days: Collection<Int> = listOf(5, 15, 25)
)

@Suppress("LongParameterList")
private fun book(
    title: String,
    author: String,
    genre: String? = null,
    language: String = "en",
    series: String? = null,
    bytes: Long = 1_000_000,
    saved: String? = null
) = FoundBook(
    title,
    title,
    author,
    listOf(FoundFile("epub", bytes, saved = saved)),
    genres = listOfNotNull(genre),
    language = language,
    series = series
)

private val Emma = book("Emma", "Jane Austen", "Классика")

private val This2026 = listOf(
    Read(zelazny("Lord of Light"), Text, 1, 432),
    Read(zelazny("Jack of Shadows"), Text, 1, 432),
    Read(zelazny("Roadmarks"), Text, 2, 432),
    Read(book("The Dispossessed Road", "Author F", "Fantasy"), Text, 2, 360),
    // The first in another language, and with it 5 books.
    Read(book("Мастер", "Автор К", "Классика", "ru"), Audio, 3, 1_020),
    Read(zelazny("Doorways in the Sand"), Text, 4, 432),
    Read(book("Untold", "Author O"), Audio, 4, 1_140),
    // With these three it is 10 books and 5,680 minutes.
    Read(zelazny("This Immortal"), Text, 5, 432),
    Read(hills(1), Audio, 5, 500, listOf(5, 15)),
    Read(hills(2), Audio, 5, 500, listOf(15, 25)),
    // 31 days in a row; the fifteenth has what is missing from 1,200.
    Read(book("Сыщик", "Автор Д", "Детектив", "ru"), Audio, 8, 1_200, (1..31).toList()),
    Read(
        book("Долгая проза", "Автор П", "Проза", "ru", bytes = 1_693_000_000, saved = "/files/long.m4b"),
        Audio,
        9,
        1_565
    ),
    Read(hills(3), Audio, 10, 500, listOf(5, 25)),
    Read(book("Длинная классика", "Автор Л", "Классика", "ru"), Text, 7, 1_045)
)

private fun zelazny(title: String) = book(title, "Roger Zelazny", "Fantasy")

private fun hills(number: Int) = book("Hills $number", "Author H", "Fantasy", series = "Hills")

private val Discworld = List(41) { book("Discworld ${it + 1}", "Terry Pratchett", "Fantasy", series = "Discworld") }

private val Watches =
    listOf("Ночной дозор", "Дневной дозор", "Сумеречный дозор").map { book(it, "Сергей Лукьяненко", "Fantasy", "ru") }

private val Before = List(29) { book("Earlier book ${it + 1}", "Earlier author ${it + 1}") }

private suspend fun World.read(book: Read) {
    val each = if (book.days.size > 10) 30 else book.minutes / book.days.size
    val rest = book.minutes - each * book.days.size
    book.days.forEachIndexed { index, day ->
        val extra = if (index == book.days.size / 2) rest else 0
        sit(book.found.title, book.kind, day(day, 14, month = book.month), each + extra)
    }
    finish(book.found.title, day(book.days.last(), 22, month = book.month))
}

private suspend fun World.december() {
    // 100 hours come in July, and the only night of the year in June.
    sit("Длинная классика", Text, day(12, 0, 30, month = 6), 100)
    sit("Длинная классика", Text, day(20, 14, month = 6), 100)
    listOf(5, 15, 20).forEach { sit("Emma", Audio, day(it, 14, month = 11), 220) }
    finish("Emma", day(20, 22, month = 11))

    sit("Nine Princes in Amber", Text, day(8, 21), 140)
    sit("Nine Princes in Amber", Text, day(9, 21), 140)
    // Then three days without, which are one too many; and 12 days in a row from the 13th.
    sit("Nine Princes in Amber", Text, day(14, 19), 20)
    mapOf(13 to 60, 14 to 45, 15 to 50, 16 to 40, 17 to 50, 18 to 20, 19 to 30, 21 to 25, 23 to 40)
        .forEach { (day, minutes) -> sit("Ананасная вода", Text, day(day, 21), minutes) }
    mapOf(15 to 10, 16 to 10, 17 to 5, 18 to 40, 20 to 55, 21 to 35, 22 to 45, 23 to 20, 24 to 15)
        .forEach { (day, minutes) -> sit("Жизнь Пи", Audio, day(day, 20), minutes) }
    sit("Белая гвардия", Text, day(24, 19), 15)
}

private suspend fun World.earlierYears() {
    val pratchett = Discworld.take(12).map { Triple(it.title, Audio, 480) }
    val watches = Watches.map { Triple(it.title, Text, 600) }
    // 184 h read in 14 books, 196 h heard in 15.
    val others = Before.mapIndexed { index, book ->
        if (index < 14) Triple(book.title, Text, if (index == 0) 900 else 780) else Triple(book.title, Audio, 784)
    }
    val start = Instant.parse("2024-01-10T08:00:00Z").toEpochMilli()
    (pratchett + others + watches).forEachIndexed { index, (title, kind, minutes) ->
        val at = start + index * 16 * 86_400_000L
        sit(title, kind, at, minutes)
        finish(title, at + minutes * 60_000L)
    }
}

private suspend fun World.sit(title: String, kind: PlaceKind, start: Long, minutes: Int) {
    val millis = minutes * 60_000L
    val offset = ZoneId.of("Europe/London").rules.getOffset(Instant.ofEpochMilli(start)).totalSeconds * 1_000
    database.sittings().put(
        Sitting(
            "$title $start",
            work(title),
            kind,
            start,
            start + millis,
            millis,
            // 42 an hour.
            pages = if (kind == Text) (minutes * 0.7).roundToInt() else 0,
            utcOffset = offset
        )
    )
}

private suspend fun World.finish(title: String, at: Long) =
    reading(title) { it.copy(fraction = 1.0, startedAt = it.startedAt ?: at, openedAt = at, finishedAt = at) }

private fun World.genre(title: String, genre: String) = database.openHelper.writableDatabase
    .execSQL("UPDATE works SET genres = ? WHERE title = ?", arrayOf(genre, title))
