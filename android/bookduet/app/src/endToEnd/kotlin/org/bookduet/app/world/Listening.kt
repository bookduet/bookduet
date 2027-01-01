@file:Suppress("MagicNumber") // The numbers of the drawings.

package org.bookduet.app.world

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.serialization.json.Json
import mockwebserver3.MockResponse
import okhttp3.Headers
import okhttp3.Headers.Companion.headersOf
import org.bookduet.app.World
import org.bookduet.library.ListenChoices
import org.bookduet.library.Settings
import org.bookduet.library.Voice
import org.bookduet.player.PhoneVoice
import org.bookduet.player.Speech
import org.bookduet.server.HasAdvice
import org.bookduet.server.Offer
import org.bookduet.server.Offers
import org.bookduet.server.Rights
import org.bookduet.sources.Ahead
import org.bookduet.sources.Corrections
import org.bookduet.sources.Narration
import org.bookduet.sources.Opened
import org.bookduet.sources.Source
import org.bookduet.sources.SourceProblem
import org.bookduet.store.Copy
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind

private val context: Context get() = ApplicationProvider.getApplicationContext()

/** One of the files of `test-resources/audio`, as a file of the phone. */
fun audioFile(name: String): File = File(context.cacheDir, name).apply {
    if (exists()) return@apply
    checkNotNull(World::class.java.getResourceAsStream("/audio/$name")).use { from -> outputStream().use(from::copyTo) }
}

/** The reader's server: it has scores, and [voices] by the language they read. */
class DrawnServer(
    private val world: World,
    private val voices: Map<String, List<String>> = RussianVoices,
    @Volatile var isAway: Boolean = false
) :
    Source,
    HasAdvice {
    override fun books(): Flow<List<FoundBook>> = flowOf(emptyList())

    override suspend fun open(copy: Copy): Opened = Opened.Here(threeChapters().path)

    override suspend fun advice(): Pair<okhttp3.HttpUrl, Headers> = world.server.url("/") to headersOf()

    override val narration = object : Narration {
        private val sample = Opened.There(world.server.url("/sample"))

        override suspend fun voices(language: String): List<Narration.Voice> {
            answer()
            return voices[language].orEmpty().mapIndexed { index, name ->
                Narration.Voice(name, name, language, listOf("Calm", "Deep")[index], sample)
            }
        }

        /** The first chapter is quickly made. The second stays as far as the drawing has it. */
        override suspend fun say(sentence: Narration.Placed, voice: String, book: String): ByteArray {
            val text = sentence.text
            answer()
            said += text
            if (text == sentence(chapter = 2, number = 109)) awaitCancellation()
            // In another book the reader has time to do something to a sentence.
            return silence(seconds = if (text.startsWith("Предложение")) 1 else 60)
        }

        override suspend fun corrections(voice: String) = teacher

        override fun ahead(voice: String) = reader
    }

    val said = CopyOnWriteArrayList<String>()
    val reader = DrawnReader(::answer)
    val teacher = DrawnTeacher(::answer)

    private fun answer() {
        if (isAway) throw SourceProblem.Unreachable("home.example", null)
    }
}

/** It was once asked for the book, and stopped when only the third chapter was made. */
class DrawnReader(private val answer: () -> Unit) : Ahead {
    @Volatile var progress = Ahead.Progress(Ahead.State.Stopped, listOf(0.0, 0.0, 1.0))

    override suspend fun of(key: String): Ahead.Progress {
        answer()
        return progress
    }

    override suspend fun make(key: String, book: Ahead.Book, atNight: Boolean) {
        answer()
        progress = progress.copy(state = Ahead.State.Waiting, atNight = atNight)
    }

    override suspend fun stop(key: String) {
        answer()
        progress = progress.copy(state = Ahead.State.Stopped)
    }
}

/** Knows two other ways to say a word, and what the reader has chosen. */
class DrawnTeacher(private val answer: () -> Unit) : Corrections {
    val corrected = CopyOnWriteArrayList<String>()
    val heard = CopyOnWriteArrayList<String>()

    override suspend fun readings(word: String, book: String): Corrections.Readings {
        answer()
        val vowels = word.indices.filter { word[it] in "аеёиоуыэюя" }
        return Corrections.Readings(word, vowels.take(2).map { word.replaceRange(it, it + 1, "${word[it]}\u0301") })
    }

    override suspend fun hear(text: String, word: String, said: String, book: String): ByteArray {
        answer()
        heard += "$said in $text"
        return silence()
    }

    override suspend fun correct(word: String, said: String, book: Corrections.Book?) {
        answer()
        corrected += "$word $said ${if (book == null) "everywhere" else "in one book"}"
    }
}

/** Nothing for some [seconds], as a WAV file. */
private fun silence(seconds: Int = 1): ByteArray {
    val rate = 8_000
    val data = rate * 2 * seconds
    return ByteBuffer.allocate(44 + data).order(ByteOrder.LITTLE_ENDIAN)
        .put("RIFF".toByteArray()).putInt(36 + data).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1)
        .putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16).put("data".toByteArray())
        .putInt(data).array()
}

private fun sentence(chapter: Int, number: Int) = "Предложение $number главы $chapter".padEnd(99, 'о') + "."

/** A book of three chapters, each half an hour long when it is read aloud. */
private fun threeChapters() = File(context.cacheDir, "chapters.fb2").apply {
    val sections = (1..3).joinToString("") { chapter ->
        val said = (1..271).joinToString("") { "<p>${sentence(chapter, it)}</p>" }
        "<section><title><p>Глава $chapter</p></title>$said</section>"
    }
    writeText("<FictionBook><body>$sections</body></FictionBook>")
}

/** A phone with one voice for each language. It says everything as silence. */
object DrawnSpeech : Speech {
    val said = CopyOnWriteArrayList<String>()

    override suspend fun voices() = listOf("ru-RU", "en-GB").map { language ->
        PhoneVoice(language, Locale.forLanguageTag(language), offline = true, quality = 300)
    }

    override suspend fun say(text: String, voice: PhoneVoice, to: File) {
        said += text
        to.writeBytes(silence())
    }
}

private val RussianVoices = mapOf("ru" to listOf("Анна", "Дмитрий"))

/** A server that can read aloud, and a phone that can too. */
val DrawnVoices = World.Part {
    nothingMade()
    sources[HomeServer.Id] = DrawnServer(this)
}

/** Белая гвардия was last listened to with a voice of the server. */
val GuardReadByAnna = World.Part {
    Settings(database.settings()).set(ListenChoices.voiceOf(work("Белая гвардия")), Voice.Server(HomeServer.Id, "Анна"))
}

private fun nothingMade() = File(context.filesDir, "voices").deleteRecursively()

/** The server's text of [title] is on the phone, as it is some time after a chapter was asked for. */
fun textOnPhone(title: String) = World.Part { saveOnPhone(title, threeChapters().path) }

/** The same for books in English. */
val EnglishVoices = World.Part {
    nothingMade()
    sources[HomeServer.Id] = DrawnServer(this, mapOf("en" to listOf("Arthur", "Eleanor")))
}

/** A server that could read aloud and has no voices for it. */
val NoVoicesYet = World.Part { sources[HomeServer.Id] = DrawnServer(this, emptyMap()) }

/** An English book on the server, opened last, that nobody has read aloud yet. Four shops sell it read. */
val HyperionToRead = World.Part {
    val text = listOf(FoundFile("epub", 1_100_000))
    val hyperion = FoundBook("hyperion", "Hyperion", "Dan Simmons", text, language = "en")
    database.books().add(HomeServer.Id, listOf(hyperion), day(2))
    reading("Hyperion") { it.copy(openedAt = day(24, 22)) }
    database.books().setScore(work("Hyperion"), 4.3, 10_000, at = clock.millis())
    inShops("£12.99")
}

/** A book that LibriVox has twice, read by two people, and four shops sell. */
val DraculaToHear = World.Part {
    val dracula = FoundBook("dracula", "Dracula", "Bram Stoker", listOf(FoundFile("epub", 900_000)), language = "en")
    database.books().add(HomeServer.Id, listOf(dracula), day(2))
    freeReadings("Dracula", "Bram Stoker", 928, 1025)
    inShops("£9.99")
}

/** Four shops have every audiobook. One of them says for how much, and one gives a file. */
private fun World.inShops(price: String) {
    val shops = listOf("Audible", "Kobo", "Apple Books", "Libro.fm").map { name ->
        val rights = if (name == "Libro.fm") Rights.Kept else Rights.TheirAppOnly
        Offer(name, name, "https://example.org/$name", price.takeIf { name == "Apple Books" }, rights)
    }
    network.add(0) { asked ->
        MockResponse(body = Json.encodeToString(Offers(emptyList(), shops)))
            .takeIf { asked.url.encodedPath.endsWith("/offers") }
    }
}

/** Жизнь Пи is on the phone, to be heard and to be read, and was left at [at] milliseconds. */
private fun listeningTo(at: Long) = World.Part {
    database.books().add(
        HomeServer.Id,
        listOf(
            FoundBook(
                "2",
                "Жизнь Пи",
                "Янн Мартел",
                listOf(FoundFile("m4b", narrator = "Илья Прудовский", minutes = 680), FoundFile("epub")),
                language = "ru"
            )
        ),
        day(2)
    )
    saveOnPhone("Жизнь Пи", audioFile("book.m4b").path)
    val place = Place(
        work("Жизнь Пи"),
        Place.ThisDevice,
        PlaceKind.Audio,
        at / 40_800_000.0,
        "$at",
        chapter = "Глава 31",
        seenAt = clock.millis()
    )
    database.places().put(place)
}

/** 14 minutes and 5 seconds into chapter 31. */
val DrawnPlace = listeningTo(13_872_000)

/** A little over 12 minutes before the end of the chapter. */
val NearTheEnd = listeningTo(14_294_000)

/** Белая гвардия is heard too, from a file on the phone, a little over 12 minutes before the end of a chapter. */
val GuardIsHeard = World.Part {
    val narrated = FoundFile("m4b", narrator = "Первый чтец", minutes = 680)
    val book = FoundBook("1", "Белая гвардия", "Михаил Булгаков", listOf(narrated), language = "ru")
    database.books().add(HomeServer.Id, listOf(book), day(2))
    val work = work("Белая гвардия")
    val copy = database.books().copies(work).first { it.narrator != null }
    database.books().setSaved(copy.id, audioFile("book.m4b").path)
    val at = 14_294_000L
    database.places().put(
        Place(work, Place.ThisDevice, PlaceKind.Audio, at / 40_800_000.0, "$at", seenAt = clock.millis())
    )
}

/** Two narrators of Белая гвардия: one on the server, one in a shop. */
val DrawnNarrators = World.Part {
    database.books().add(
        HomeServer.Id,
        listOf(
            FoundBook(
                "1",
                "Белая гвардия",
                "Михаил Булгаков",
                listOf(FoundFile("epub"), FoundFile("m4b", narrator = "Первый чтец", minutes = 760)),
                language = "ru"
            )
        ),
        day(2)
    )
    val score = checkNotNull(World::class.java.getResource("/score.json")).readText()
    network += { asked -> if (asked.url.encodedPath == "/score") MockResponse(body = score) else null }
    network += { asked -> if (asked.url.encodedPath == "/offers") MockResponse(body = LitresOffer) else null }
}

private const val LitresOffer = """{"books": [], "audiobooks": [
    {"shop": "litres", "name": "Litres", "address": "https://www.litres.ru/search/?q=1", "rights": "Kept"}]}"""
