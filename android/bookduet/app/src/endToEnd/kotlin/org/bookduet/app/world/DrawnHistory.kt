@file:Suppress("MagicNumber") // The numbers of the drawings.

package org.bookduet.app.world

import android.content.Context
import android.net.Uri
import androidx.core.os.LocaleListCompat
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import mockwebserver3.MockResponse
import org.bookduet.app.World
import org.bookduet.nav.PickedFile
import org.bookduet.server.ReadersTaste
import org.bookduet.store.Answer
import org.bookduet.store.Connected
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.store.Import
import org.bookduet.store.Match
import org.bookduet.store.Named
import org.bookduet.store.Other
import org.bookduet.store.Past
import org.bookduet.store.PastGift
import org.bookduet.store.PastGroup
import org.bookduet.store.PastSitting
import org.bookduet.store.PlaceKind
import org.bookduet.store.Reading
import org.bookduet.store.Setting
import org.bookduet.store.Taste
import org.bookduet.store.TasteKind

private const val Christie = "Agatha Christie"

private class Brought(val number: Int, val title: String, val author: String, val group: PastGroup) {
    val asin = "B00%07d".format(number)
    val finished = LocalDate.of(2025, 5, 3).minusDays(number.toLong())
}

/** The 412 books of the drawings. Nobody read these; the titles without a number are real ones. */
private val Books: List<Brought> = buildList {
    fun add(count: Int, group: PastGroup, author: String, vararg titles: String) = repeat(count) {
        add(Brought(size, titles.getOrNull(it) ?: "$author, book ${size + 1}", author, group))
    }
    fun fill(upTo: Int, group: PastGroup) {
        while (size < upTo) add(1, group, "Author ${size % 90 + 1}")
    }
    add(11, PastGroup.Read, "Roger Zelazny", "Nine Princes in Amber", "The Guns of Avalon", "The Courts of Chaos")
    add(4, PastGroup.Read, Christie, "And Then There Were None", "Nemesis", "Curtain", "Endless Night")
    add(5, PastGroup.Read, "Виктор Пелевин", "Омон Ра", "Generation «П»", "Чапаев и Пустота")
    fill(186, PastGroup.Read)
    fill(186 + 65, PastGroup.Started)
    add(14, PastGroup.Children, "Julia Donaldson", "The Gruffalo", "Zog", "Stick Man", "Room on the Broom")
    repeat(50) { add(1, PastGroup.Children, "Children's author ${it + 1}") }
    add(5, PastGroup.Unopened, Christie, "Crooked House")
    add(1, PastGroup.Unopened, "Виктор Пелевин", "Непобедимое Солнце")
    fill(412, PastGroup.Unopened)
}

/** Everything of the reader's taste that G1 shows, with a history that was brought and looked through before. */
val DrawnTaste = World.Part {
    database.settings().put(Setting(ReadersTaste.Words, "Умная проза с юмором, без ужасов."))
    listOf(
        Taste(kind = TasteKind.Genre, name = "Fantasy", liked = true),
        Taste(kind = TasteKind.Author, name = "Зелазны", liked = true),
        Taste(kind = TasteKind.Genre, name = "Horror", liked = false)
    ).forEach { database.tastes().put(it) }
    val import = database.imports().start(Import(format = "kindle", from = "Kindle", at = day(20), done = true))
    // One the reader took out by hand, and one for children that they like themselves: 251 of 412 count.
    val out = "Nemesis"
    val liked = Books.last { it.group == PastGroup.Children }
    val guard = "The White Guard"
    val _ = database.others().remember(Other(key = "w1", title = "Белая гвардия", author = "Михаил Булгаков"))
    var counting = 0
    database.pastBooks().keep(
        Books.map { book ->
            val counts = book.title != out && (book == liked || book.group in listOf(PastGroup.Read, PastGroup.Started))
            val match = when {
                !counts -> Match.None
                counting < 238 -> Match.Found
                counting < 238 + 7 -> Match.Unsure
                else -> Match.None
            }
            val isGuard = match == Match.Unsure && counting == 238
            if (counts) counting++
            Past(
                import = import,
                title = if (isGuard) guard else book.title,
                author = if (isGuard) "Bulgakov" else book.author,
                opened = book.group != PastGroup.Unopened,
                finished = book.group == PastGroup.Read,
                forChildren = book.group == PastGroup.Children,
                counts = counts,
                match = match,
                work = if (isGuard) work("Белая гвардия") else null,
                key = if (match == Match.Unsure) "w1" else null
            )
        }
    )
    addToStatistics(import)
}

/** Each book that counts was read in an hour. */
private suspend fun World.addToStatistics(import: Long) {
    val counting = database.pastBooks().all(import).filter { it.counts }
    val works = database.copying().worksOf(counting.map { Named(it.title, it.author) }, day(20))
    val finished = Books.associate { it.title to it.finished.atTime(20, 0).toInstant(ZoneOffset.UTC).toEpochMilli() }
    database.pastBooks().give(emptyList(), counting.zip(works) { past, work -> PastGift(past.id, gaveTo = work) })
    database.pastBooks().addSittings(
        counting.map {
            val at = finished[it.title] ?: day(1)
            PastSitting(import, it.same, PlaceKind.Text, at, at + Hour, Hour, 0)
        }
    )
    database.pastBooks().giveSittings(import)
}

private const val Hour = 3_600_000L

/** The one that was taken out by hand is in the library. */
val HasNemesis = World.Part {
    val nemesis = FoundBook("nemesis", "Nemesis", Christie, listOf(FoundFile("epub", 1_000_000)), language = "en")
    database.books().add(HomeServer.Id, listOf(nemesis), day(1))
    database.openHelper.writableDatabase
        .execSQL("UPDATE past SET work = ? WHERE title = ?", arrayOf<Any>(work("Nemesis"), "Nemesis"))
}

/** Two more sources, for the row that brings a history from them. */
val SourcesWithHistory = World.Part {
    database.connections().put(Connected("calibre-1", "calibre", "Calibre", "http://calibre.home", addedAt = day(3)))
    database.connections().put(
        Connected("shelf-1", "audiobookshelf", "Audiobookshelf", "http://audio.home", addedAt = day(4))
    )
}

/** The reader has Amazon's file on the phone. */
val AmazonsFile = World.Part { phone.file = picked("Kindle.zip") { zip(it) } }

private fun picked(name: String, write: (File) -> Unit): PickedFile {
    val file = File(ApplicationProvider.getApplicationContext<Context>().cacheDir, name).also(write)
    return PickedFile(Uri.fromFile(file).toString(), name)
}

private fun zip(file: File) = ZipOutputStream(file.outputStream()).use { zip ->
    fun put(name: String, lines: List<String>) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(lines.joinToString("\n", "\uFEFF").toByteArray())
    }
    fun quoted(text: String) = "\"$text\""
    put(
        "Kindle.UnifiedLibraryIndex/CustomerAuthorNameRelationship.csv",
        listOf("\"Product Name\",\"ASIN\",\"Author Name\"") +
            Books.map { "${quoted(it.title)},${it.asin},${quoted(it.author)}" }
    )
    put(
        "Kindle.UnifiedLibraryIndex/CustomerGenres.csv",
        listOf("ASIN,Product Name,Genre") +
            Books.filter { it.group == PastGroup.Children }.map { "${it.asin},${quoted(it.title)},Children's eBooks" }
    )
    put(
        "Kindle.Devices.ReadingSession/Kindle.Devices.ReadingSession.csv",
        listOf("start_timestamp,end_timestamp,ASIN,content_type,total_reading_millis,number_of_page_flips") +
            Books.filter { it.group in listOf(PastGroup.Read, PastGroup.Started) }
                .map { "${it.finished}T20:00:00Z,${it.finished}T21:00:00Z,${it.asin},EBOK,3600000,60" }
    )
    put(
        "Kindle.UserUniqueTitlesCompleted.csv",
        listOf("asin_date_and_content_type,personal_document_id,product_name") + Books
            .filter { it.group == PastGroup.Read }.map { "${it.asin}_${it.finished}_EBOK_MANUAL,,${quoted(it.title)}" }
    )
    Books.filter { it.group == PastGroup.Unopened || it.group == PastGroup.Children }.forEach {
        put(
            "Digital.Content.Ownership/${it.number}.json",
            listOf(
                """{"rights":[{"rightStatus":"Active","origin":{"originType":"Purchase"}}],"resource":""" +
                    """{"ASIN":"${it.asin}","Product Name":"${it.title}","resourceType":"KindleEBook"}}"""
            )
        )
    }
}

/** A table that no format knows, with ratings out of 10. */
fun World.pickBooksCsv() {
    phone.file = picked("books.csv") { file ->
        val rows = List(312) { number ->
            val day = LocalDate.of(2025, 5, 3).minusDays(number.toLong())
            if (number == 0) "Dracula,Bram Stoker,8,$day" else "Book $number,Writer $number,${number % 10 + 1},$day"
        }
        file.writeText((listOf("Name,Writer,Stars,Date") + rows).joinToString("\n"))
    }
}

/** A reader on FantLab, as the site's own service tells of them. */
val FantLabReader = World.Part {
    val marks = List(248) {
        """{"mark":${it % 10 + 1},"work_author":"Автор ${it + 1}","work_name":"Книга ${it + 1}","work_type":"роман"}"""
    }
    network += { request ->
        val page = request.url.queryParameter("page")?.toInt() ?: 1
        val body = when (request.url.encodedPath) {
            "/userlogin" -> """{"user_id":123}""".takeIf { request.url.queryParameter("usersearch") == "reader" }
            "/user/123" -> """{"user_id":123,"login":"reader","markcount":248}"""
            "/user/123/marks" ->
                """{"total_count":248,"items":${marks.drop((page - 1) * 200).take(200)}}"""
            else -> null
        }
        body?.takeIf { request.headers["Site"] == "api.fantlab.ru" }?.let { MockResponse(body = it) }
    }
}

/** Three books that were picked as liked, and one to pick that the server told of the last time it was there. */
val PickedBooks = World.Part {
    val import = database.imports().start(Import(format = Import.Liked, from = "", at = day(24), done = true))
    database.pastBooks().keep(
        listOf("Белая гвардия" to "Михаил Булгаков", "Жизнь Пи" to "Янн Мартел", "Ананасная вода" to "Виктор Пелевин")
            .map { (title, author) ->
                Past(import = import, title = title, author = author, stars = 5.0, finished = true, work = work(title))
            }
    )
    answered(
        "best?order=loved&languages=$languages",
        """{"id":"loved","name":"Loved","books":""" +
            """[{"key":"w5","title":"The Courts of Chaos","author":"Roger Zelazny"}]}"""
    )
}

/** Read books of the genres that G11 shows first, and one more that the reader likes. */
val GenresRead = World.Part {
    val books = listOf("sf", "sf", "sf", "sf", "sf_fantasy", "sf_fantasy", "sf_fantasy", "humor", "humor")
        .mapIndexed { at, genre ->
            val file = FoundFile("epub")
            FoundBook("genre $at", "Read before, $at", "Author ${at + 1}", listOf(file), genres = listOf(genre))
        }
    database.books().add(HomeServer.Id, books, day(2))
    books.forEach { database.readings().put(Reading(work(it.title), fraction = 1.0, finishedAt = day(1))) }
    database.tastes().put(Taste(kind = TasteKind.Genre, name = "Dystopia", liked = true))
}

/** What the server found for "дет" the last time it was there. */
val AnswerForDet = World.Part {
    answered(
        "search?text=дет&country=GB&languages=$languages",
        """{"books":[{"key":"w8","title":"A case in orbit","author":"Dette Example",""" +
            """"themes":["Detectives in space"]}],"authors":[{"name":"Dette Example","books":3}]}"""
    )
}

private suspend fun World.answered(question: String, body: String) = database.answers().put(
    Answer(question, body, LocalDate.of(2026, 12, 24).atStartOfDay().toEpochSecond(ZoneOffset.UTC))
)

private val languages: String
    get() = LocaleListCompat.getAdjustedDefault()
        .let { all -> List(all.size()) { all[it]?.language } }.distinct().joinToString(",")
