@file:Suppress("MagicNumber") // The numbers of the drawings.

package org.bookduet.app.world

import android.content.Context
import android.provider.Settings.System.TIME_12_24
import android.provider.Settings.System.putString
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlinx.coroutines.flow.first
import org.bookduet.app.Checks
import org.bookduet.app.World
import org.bookduet.library.Settings
import org.bookduet.library.sync.Syncing
import org.bookduet.screen.reader.look.PageLook
import org.bookduet.screen.reader.look.pageLook
import org.bookduet.screen.reader.page.FromPage
import org.bookduet.store.Answer
import org.bookduet.store.Mark
import org.bookduet.store.MarkKind
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind

/** Of a book of 312 pages with 1800 characters on each, as a page is counted. */
private const val Pages = 312
private const val OnPage = 1800

/** The page each chapter starts on, somewhat below its top: the screen holds less than a printed page. */
private val Starts =
    listOf(5.0, 19.0, 38.0, 61.0, 79.0, 100.4, 116.0, 131.0, 144.0, 160.0, 174.0, 190.0, 203.0, 219.0) +
        listOf(233.0, 246.0, 260.0, 275.0, 289.0, 302.0)

/** The first chapter of each part. */
private val Parts = mapOf(1 to "Часть первая", 8 to "Часть вторая", 12 to "Часть третья")

private const val Opening = "Велик был год и страшен год по рождестве Христовом 1918, от начала же революции второй. " +
    "Был он обилен летом солнцем, а зимою снегом, и особенно высоко в небе стояли две звезды: "
private const val Evening = "звезда пастушеская — вечерняя Венера"
private const val Arrow = "Но дни и в мирные и в кровавые годы летят как стрела"

/** Where the word that is searched for stands: the page, what is before it and after. */
private val Stars = listOf(
    Triple(9.4, "Над крышами горела ", " Венера, и снег под нею был синим."),
    Triple(47.3, "Одна ", " висела над самым садом."),
    Triple(88.5, "Последняя ", " погасла к утру."),
    Triple(120.4, "Чужая ", " смотрела в окно."),
    Triple(155.5, "Далёкая ", " дрожала в воде."),
    Triple(211.5, "Горела красная ", " над тёмной рекою."),
    Triple(262.4, "Бледная ", " стояла над станцией."),
    Triple(310.5, "Тихо ", " играла над лесом.")
)

private const val Star = "звезда"

private fun fraction(page: Double) = (page - 1) / Pages

/** A place [below] the top of [page]. */
private fun start(page: Double, below: Double = 0.5) = fraction(page + below)

/** The book of the drawings as a real file. Its first lines are Bulgakov's; the rest only fills its pages. */
private fun guard(): String {
    val random = Random(1918)
    val text = StringBuilder()
    var written = 0
    fun paragraph(words: String) {
        text.append("<p>").append(words).append("</p>")
        written += words.length
    }
    fun fill(to: Double) {
        val end = (to * Pages * OnPage).roundToInt()
        while (end - written > 0) paragraph(words(random, minOf(end - written, 420)))
    }
    val stars = Stars.toMutableList()
    text.append(
        """<?xml version="1.0" encoding="utf-8"?><FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0">"""
    )
    text.append(
        "<description><title-info><book-title>Белая гвардия</book-title><lang>ru</lang></title-info></description>"
    )
    text.append("<body><section><title><p>От издателя</p></title>")
    fill(start(Starts.first()))
    text.append("</section>")
    Starts.forEachIndexed { index, page ->
        val part = Parts[index + 1]
        if (part != null) {
            if (index > 0) text.append("</section>")
            text.append("<section><title><p>$part</p></title>")
        }
        fill(start(page))
        text.append("<section><title><p>Глава ${index + 1}</p></title>")
        if (index == 0) {
            paragraph(Opening + Evening + " и красный, дрожащий Марс.")
            paragraph("$Arrow, и молодые Турбины не заметили, как в крепком морозе наступил белый, мохнатый декабрь.")
        }
        val end = Starts.getOrNull(index + 1)?.let { start(it) } ?: 1.0
        while (stars.isNotEmpty() && fraction(stars.first().first) < end) {
            val (at, before, after) = stars.removeAt(0)
            fill(fraction(at))
            paragraph(before + Star + after)
        }
        fill(end)
        text.append("</section>")
    }
    return text.append("</section></body></FictionBook>").toString()
}

private val Vocabulary = (
    "город снег улица окно дом лампа вечер мороз книга рука голос дорога двор ветер печь стена "
        + "часы белый тёмный старый тихий долгий шёл стоял видел молчал горел падал над под через около совсем опять"
    ).split(' ')

private fun words(random: Random, length: Int): String = buildString {
    while (this.length < length) {
        append(if (isEmpty()) "И " else " ").append(Vocabulary.random(random))
        if (random.nextInt(9) == 0) append(",")
    }
    setLength(length)
    if (length > 1) setCharAt(length - 1, '.')
}

/** The same as the page of [PaperPage] tells it. */
private val OnPaper = Paper(
    Starts.flatMapIndexed { index, page ->
        listOfNotNull(
            Parts[index + 1]?.let { Triple(it, 0, start(page)) },
            Triple("Глава ${index + 1}", 1, start(page))
        )
    },
    Pages * OnPage,
    (listOf(Triple(5.6, "высоко в небе стояли две звезды: ", " пастушеская — вечерняя Венера")) + Stars)
        .associate { (page, before, after) ->
            FromPage.Found.Hit("epubcfi(/6/4!/$page)", "…$before", Star, "$after…") to fraction(page)
        }
)

/** «Белая гвардия» as a file on the phone, open on the page of the drawings. */
val Guard = World.Part {
    val file = File(ApplicationProvider.getApplicationContext<Context>().cacheDir, "guard.fb2")
    if (!file.exists()) file.writeText(guard())
    paper = OnPaper
    val work = work("Белая гвардия")
    val copy = database.books().copies(work).first { it.source == Phone.Id }
    database.books().setSaved(copy.id, file.path)
    database.places().put(
        Place(work, Place.ThisDevice, PlaceKind.Text, start(5.0, below = 0.7), "", seenAt = day(22), copy = copy.id)
    )
}

/** What the area of reading asks of the database. */
suspend fun World.marks(title: String): List<Mark> = database.marks().of(work(title)).first()

suspend fun World.twoPages(title: String): Boolean? = database.readings().of(work(title)).first()?.twoPages

suspend fun World.pageLook(): PageLook = Settings(database.settings()).pageLook().first()

val TwoPagesInGuard = World.Part { reading("Белая гвардия") { it.copy(twoPages = true) } }

/** Two highlights and two bookmarks, one of them in the audiobook. */
val GuardMarks = World.Part {
    val work = work("Белая гвардия")
    val text = Mark(
        "1",
        work,
        MarkKind.Highlight,
        at = "epubcfi(/6/4!/1)",
        fraction = start(5.0),
        madeAt = day(24),
        page = 5
    )
    listOf(
        text.copy(text = Evening, note = "Ask grandfather about this."),
        text.copy(id = "2", text = "$Arrow…", fraction = start(5.0, below = 0.6), colour = 1),
        text.copy(
            id = "3",
            kind = MarkKind.Bookmark,
            at = "epubcfi(/6/4!/3)",
            fraction = start(38.0),
            page = 38,
            chapter = "Глава 3"
        ),
        text.copy(
            id = "4",
            kind = MarkKind.Bookmark,
            inAudio = true,
            at = (72 * 60_000).toString(),
            fraction = 0.1,
            page = null,
            chapter = "глава 2"
        )
    ).forEach { database.marks().put(it) }
}

/** As if the home server had been asked about it, and had known of no other device. */
val CheckedLately = World.Part {
    val twoMinutesAgo = clock.millis() - 2 * 60_000
    database.answers().put(Answer(Syncing.question(work("Белая гвардия")), "", twoMinutesAgo))
}

val FurtherOnTablet = World.Part {
    clockOf24Hours()
    database.places().put(
        Place(
            work("Белая гвардия"),
            "tablet",
            PlaceKind.Text,
            start(41.0),
            "",
            page = 41,
            deviceName = "tablet",
            seenAt = day(23, 22, 10)
        )
    )
}

/** A dictionary on the phone that explains the word the drawing holds. */
val GuardDictionary = World.Part {
    dictionaries().deleteRecursively()
    dictionary(
        "ru-ru",
        "ru",
        "ru",
        mapOf("пастушеская" to "«Пастушеская звезда»: old name for Venus, seen at dusk when the herds come home.")
    )
}

/** The clock of the drawings. */
fun clockOf24Hours() {
    if (Checks.OnPhone) {
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("settings put system $TIME_12_24 24").close()
    } else {
        val phone = ApplicationProvider.getApplicationContext<Context>().contentResolver
        putString(phone, TIME_12_24, "24")
    }
}
