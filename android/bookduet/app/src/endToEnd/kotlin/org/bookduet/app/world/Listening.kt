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
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import mockwebserver3.MockResponse
import okhttp3.Headers
import okhttp3.Headers.Companion.headersOf
import org.bookduet.app.World
import org.bookduet.player.PhoneVoice
import org.bookduet.player.Speech
import org.bookduet.server.HasAdvice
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

/** The reader's server: it has scores, and two voices that read Russian. */
class DrawnServer(private val world: World) : Source, HasAdvice {
    private val made = mutableSetOf<Int>()

    override fun books(): Flow<List<FoundBook>> = flowOf(emptyList())

    override suspend fun open(copy: Copy): Opened = throw SourceProblem.NotFound()

    override suspend fun advice(): Pair<okhttp3.HttpUrl, Headers> = world.server.url("/") to headersOf()

    override val narration = object : Narration {
        private val sample = Opened.There(world.server.url("/sample"))

        override suspend fun voices(language: String) = if (language != "ru") {
            emptyList()
        } else {
            listOf(
                Narration.Voice("anna", "Анна", language, "Calm", sample),
                Narration.Voice("dmitry", "Дмитрий", language, "Deep", sample)
            )
        }

        override suspend fun chapters(key: String, voice: String) =
            (1..3).map { Narration.Chapter(it, "Глава $it", 31, if (it in made) 1.0 else 0.0) }

        /** The first chapter is quickly made. The others stay as far as the drawing has them. */
        override fun make(key: String, voice: String, chapter: Int): Flow<Double> = flow {
            emit(0.4)
            if (chapter > 1) awaitCancellation()
            made += chapter
            emit(1.0)
        }

        override suspend fun open(key: String, voice: String, chapter: Int) = Opened.Here(audioFile("short.mp3").path)
    }
}

/** A phone with one voice for each language. It says everything as silence. */
object DrawnSpeech : Speech {
    val said = CopyOnWriteArrayList<String>()

    override suspend fun voices() = listOf("ru-RU", "en-GB").map { language ->
        PhoneVoice(language, Locale.forLanguageTag(language), offline = true, quality = 300)
    }

    override suspend fun say(text: String, voice: PhoneVoice, to: File) {
        said += text
        val rate = 8_000
        val data = rate * 2
        to.writeBytes(
            ByteBuffer.allocate(44 + data).order(ByteOrder.LITTLE_ENDIAN)
                .put("RIFF".toByteArray()).putInt(36 + data).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1)
                .putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16).put("data".toByteArray())
                .putInt(data).array()
        )
    }
}

/** A server that can read aloud, and a phone that can too. */
val DrawnVoices = World.Part {
    File(context.filesDir, "narration").deleteRecursively()
    sources[HomeServer.Id] = DrawnServer(this)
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
