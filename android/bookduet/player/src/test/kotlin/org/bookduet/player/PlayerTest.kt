package org.bookduet.player

import android.net.Uri
import androidx.media3.common.Player as SoundPlayer
import com.google.common.truth.Truth.assertThat
import java.io.File
import java.net.ServerSocket
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.HttpUrl
import okio.Buffer
import org.bookduet.library.Choices
import org.bookduet.library.Here
import org.bookduet.library.ListenChoices
import org.bookduet.library.Playing
import org.bookduet.library.Progress
import org.bookduet.library.Sleep
import org.bookduet.library.Voice
import org.bookduet.sources.Opened
import org.bookduet.store.FoundFile
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.bookduet.store.isAudio
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class PlayerTest {
    private val listener = Listener()
    private val player = listener.player
    private val now get() = checkNotNull(listener.now)

    @After
    fun close() = listener.close()

    private fun play(work: Long, voice: Voice? = null, atMillis: Long? = null) {
        player.play(work, voice, atMillis)
        soon("the book") { listener.now?.work == work && now.ofMillis != null }
        soon("the sound") {
            if (!player.deck.player.isPlaying) listener.hear(20)
            player.deck.player.isPlaying
        }
    }

    private fun pause(work: Long, kind: PlaceKind = PlaceKind.Audio) = player.pause().let {
        soon("the place") { listener.place(work, kind)?.seenAt == listener.clock.millis() }
        checkNotNull(listener.place(work, kind))
    }

    /** The reader reads on by eye, a moment later. */
    private fun read(work: Long, fraction: Double, at: String) {
        listener.clock.now += 1_000
        waitFor { listener.progress.at(Here(work, PlaceKind.Text, fraction, at)) }
    }

    /** The sentence a voice starts with. With no sound to come out, it may be further a moment later. */
    private fun startOf(work: Long) = told { play(work) }.firstNotNullOf { it?.sentence }

    private fun saidOf(work: Long) = checkNotNull(listener.place(work, PlaceKind.Text)).at

    /** Everything that is told of the player while [what] goes on. */
    private fun told(what: () -> Unit): List<Playing?> {
        val all = mutableListOf<Playing?>()
        val watching = CoroutineScope(Dispatchers.Main.immediate).launch { player.now.collect { all += it } }
        what()
        watching.cancel()
        return all
    }

    private val part get() = now.atMillis.toDouble() / now.ofMillis!!

    private fun words(count: Int) = List(count) { "Word $it." }

    private fun text(sentences: List<String>): FoundFile {
        val file = File(listener.context.cacheDir, "text.fb2")
        val half = sentences.chunked(sentences.size / 2) { part ->
            part.joinToString("", "<section>", "</section>") { "<p>$it</p>" }
        }
        file.writeText("<FictionBook><body>${half.joinToString("")}</body></FictionBook>")
        return FoundFile("fb2", saved = file.path)
    }

    @Test
    fun `plays a file and keeps the place, by ear and by eye`() {
        val work = listener.recording()
        play(work, atMillis = 9_000)
        assertThat(now.chapter).isEqualTo("Начало")
        assertThat(now.chapters.map { it.atMillis }).containsExactly(0L, 10_000L, 20_000L).inOrder()

        listener.hear(3_000)
        assertThat(now.atMillis).isGreaterThan(10_000)
        assertThat(now.chapter).isEqualTo("Середина")

        val place = pause(work)
        assertThat(now.paused).isTrue()
        assertThat(place.at.toLong()).isEqualTo(now.atMillis)
        assertThat(place.chapter).isEqualTo("Середина")
        soon("the place in the text") {
            abs(listener.place(work, PlaceKind.Text)!!.fraction - now.atMillis / 30_000.0) < 0.01
        }
        assertThat(listener.lastBook.work).isEqualTo(work)
    }

    @Test
    fun `goes on where it stopped, and a little before that after a long pause`() {
        val work = listener.recording()
        play(work, atMillis = 15_000)
        pause(work)
        player.stop()
        assertThat(listener.now).isNull()

        play(work)
        assertThat(now.atMillis).isWithin(200).of(15_000)

        pause(work)
        listener.clock.now += 60 * 60_000
        player.resume()
        assertThat(now.atMillis).isWithin(200).of(5_000)
    }

    @Test
    fun `what was read by eye after a pause isn't overwritten`() {
        val work = listener.recording()
        play(work, atMillis = 3_000)
        pause(work)
        read(work, 0.8, Eighty)
        player.saveNow()
        player.stop()
        waitFor { delay(200) }
        assertThat(saidOf(work)).isEqualTo(Eighty)
        assertThat(waitFor { listener.database.readings().of(work).first() }!!.fraction).isEqualTo(0.8)
    }

    @Test
    fun `a voice goes on from where the reader read on during a pause`() {
        val work = listener.recording()
        play(work, atMillis = 3_000)
        pause(work)
        read(work, 0.8, Eighty)
        soon("the place to go on from") { player.readTo?.at == Eighty }
        player.play(work)
        assertThat(now.atMillis).isWithin(200).of(24_000)

        // The page the voice was on starts a little before it: that is no place read on to.
        player.pause()
        read(work, part - 0.008, "epubcfi(/6/4!/4/2/1:9)")
        soon("the page") { player.readTo?.at != Eighty }
        val at = now.atMillis
        player.resume()
        assertThat(now.atMillis).isWithin(200).of(at)

        // Nor is it one when the reader has since said where to go on.
        player.pause()
        read(work, 0.2, Eighty)
        soon("the place") { player.readTo?.at == Eighty }
        player.seek(12_000)
        player.resume()
        assertThat(now.atMillis).isWithin(200).of(12_000)
    }

    @Test
    fun `skipping during a pause is no sitting`() {
        val work = listener.recording()
        play(work, atMillis = 3_000)
        listener.hear(200)
        pause(work)
        repeat(3) {
            player.skip(5)
            soon("the place") { listener.place(work, PlaceKind.Audio)?.at == "${now.atMillis}" }
        }
        val sittings = waitFor { listener.database.sittings().of(work).first() }
        assertThat(sittings.map { it.millis > 0 }).containsExactly(true)
    }

    @Test
    fun `skips, and never off the ends`() {
        play(listener.recording(), atMillis = 15_000)
        player.skip(-10)
        assertThat(now.atMillis).isWithin(200).of(5_000)
        player.skip(-10)
        assertThat(now.atMillis).isEqualTo(0)
        player.skip(12)
        assertThat(now.chapterIndex).isEqualTo(1)
    }

    @Test
    fun `parts are one book`() {
        val folder = File(listener.context.cacheDir, "parts").apply { mkdirs() }
        listOf(
            "short.m4a",
            "short.mp3"
        ).forEachIndexed { index, name -> audio(name).copyTo(folder.resolve("000$index")) }
        play(listener.book(FoundFile("mp3", saved = folder.path)), atMillis = 29_000)
        assertThat(now.ofMillis!!).isGreaterThan(59_000)
        assertThat(now.chapters).hasSize(6)

        listener.hear(3_000)
        soon("the second part") {
            listener.hear(20)
            now.chapterIndex == 3
        }
        assertThat(player.deck.piece).isEqualTo(1)
    }

    @Test
    fun `stops at the end of the chapter, and goes back a little for the next time`() {
        val work = listener.recording()
        play(work, atMillis = 7_000)
        player.sleep(Sleep.EndOfChapter)
        assertThat(now.sleep).isEqualTo(Sleep.EndOfChapter)

        soon("the end of the chapter") {
            listener.hear(20)
            now.paused
        }
        assertThat(now.atMillis).isWithin(1_000).of(5_000)
        assertThat(now.sleep).isNull()
    }

    @Test
    fun `the timer of the notification is the one the reader likes`() {
        waitFor { listener.settings.set(ListenChoices.Sleep, 30) }
        play(listener.recording())
        soon("the setting") { player.likes.value.sleep == 30 }

        player.sleepOrNot()
        assertThat((now.sleep as Sleep.At).until).isEqualTo(listener.clock.millis() + 30 * 60_000)
        player.sleepOrNot()
        assertThat(now.sleep).isNull()
    }

    @Test
    fun `a book heard to the end is finished, and starts again after that`() {
        val work = listener.recording()
        play(work, atMillis = 29_000)
        soon("the end") {
            listener.hear(20)
            now.finished
        }
        soon("the reading") { waitFor { listener.database.readings().of(work).first()?.finishedAt != null } }
        assertThat(now.paused).isTrue()

        player.stop()
        play(work)
        assertThat(now.atMillis).isLessThan(1_000)
        assertThat(now.finished).isFalse()
    }

    @Test
    fun `a book keeps its speed`() {
        val work = listener.recording()
        play(work)
        player.speed(1.2f)
        soon("the speed") { now.speed == 1.2f }
        player.stop()
        play(work)
        soon("the speed") { now.speed == 1.2f }
        player.pause()
        player.speed(1.5f)
        soon("the speed, though nothing moves") { now.speed == 1.5f }
    }

    @Test
    fun `the phone reads a book without a narrator, sentence by sentence`() {
        val work = listener.book(text(words(40)), source = "phone")
        assertThat(startOf(work)).isEqualTo("epubcfi(/6/2!/4,/2/2/1:0,/2/2/1:7)")
        assertThat(now.voice).isEqualTo(Voice.Phone)
        // No sound comes out here, so how long each sentence takes says nothing.
        soon("another sentence") {
            listener.hear(20)
            now.sentence != "epubcfi(/6/2!/4,/2/2/1:0,/2/2/1:7)"
        }
        soon("the sentences after it") {
            listener.hear(20)
            listener.speech.said.size > 2
        }
        assertThat(listener.speech.said.toList()).containsAtLeast("Word 0.", "Word 1.", "Word 2.").inOrder()
        player.pause()
        val start = checkNotNull(now.sentence).replace("/4,/", "/4/").substringBefore(',')
        soon("the place in the text") { listener.place(work, PlaceKind.Text)?.at?.dropLast(1) == start }
        // Of two copies only this one has that sentence there.
        val copy = waitFor { listener.database.books().copies(work) }.single().id
        assertThat(now.textOf).isEqualTo(copy)
        assertThat(listener.place(work, PlaceKind.Text)?.copy).isEqualTo(copy)
    }

    @Test
    fun `a voice starts at a place in the text`() {
        val work = listener.book(text(words(40)), source = "phone")
        player.playFrom(work, "epubcfi(/6/4!/4/2/6,/1:2,/1:5)", 0.55)
        soon("the book") { listener.now?.ofMillis != null }
        assertThat(now.sentence).isEqualTo("epubcfi(/6/4!/4,/2/6/1:0,/2/6/1:8)")
        soon("the sound") {
            listener.hear(20)
            player.deck.player.isPlaying
        }

        // The same book is not opened again.
        player.playFrom(work, "epubcfi(/6/2!/4/2/4/1:3)", 0.03)
        assertThat(now.sentence).isEqualTo("epubcfi(/6/2!/4,/2/4/1:0,/2/4/1:7)")
    }

    @Test
    fun `a voice goes on where the reader stopped reading`() {
        val work = listener.book(text(words(40)), source = "phone")
        waitFor {
            val here = Here(work, PlaceKind.Text, 0.55, "epubcfi(/6/4!/4/2/6/1:0)")
            with(listener.database) { Progress(books(), readings(), places(), sittings(), listener.clock).at(here) }
        }
        assertThat(startOf(work)).isEqualTo("epubcfi(/6/4!/4,/2/6/1:0,/2/6/1:8)")
    }

    @Test
    fun `goes on at the exact place that came with the page`() {
        val work = listener.recording()
        val copy = waitFor { listener.database.books().copies(work) }.single().id
        val read = Place(
            work,
            Place.ThisDevice,
            PlaceKind.Text,
            0.7,
            "epubcfi(/6/2!/4)",
            seenAt = listener.clock.millis()
        )
        val heard = Place(work, Place.ThisDevice, PlaceKind.Audio, 0.4, "12000", seenAt = read.seenAt - 1, copy = copy)
        waitFor { listOf(read, heard).forEach { listener.database.places().put(it) } }
        play(work)
        assertThat(now.atMillis).isWithin(300).of(12_000)
        assertThat(pause(work).copy).isEqualTo(copy)
    }

    @Test
    fun `another voice goes on as far in the book`() {
        val work = listener.book(FoundFile("m4b", saved = audio("short.m4a").path), text(words(40)), source = "phone")
        play(work, atMillis = 15_000)
        // Where it starts: with no sound to come out, a voice may be sentences ahead a moment later.
        val first = told { play(work, Voice.Phone) }.filterNotNull().first {
            it.voice == Voice.Phone &&
                it.sentence != null
        }
        assertThat(first.atMillis.toDouble() / first.ofMillis!!).isWithin(0.03).of(0.5)

        player.stop()
        play(work)
        assertThat(now.voice).isEqualTo(Voice.Phone)
    }

    @Test
    fun `follows the voice chosen for its book, and stays paused`() {
        val copies = arrayOf(FoundFile("m4b", saved = audio("short.m4a").path), text(words(40)))
        val work = listener.book(*copies, source = "phone")
        play(work, atMillis = 15_000)
        pause(work)
        waitFor { listener.settings.set(ListenChoices.voiceOf(work), Voice.Phone) }
        soon("the other voice") { now.voice == Voice.Phone && now.sentence != null }
        assertThat(now.paused).isTrue()
        assertThat(player.deck.player.playWhenReady).isFalse()
        assertThat(part).isWithin(0.03).of(0.5)
    }

    @Test
    fun `a voice chosen while nothing plays starts as far in the book`() {
        val copies = arrayOf(FoundFile("m4b", saved = audio("short.m4a").path), text(words(40)))
        val work = listener.book(*copies, source = "phone")
        play(work, atMillis = 15_000)
        pause(work)
        player.stop()
        waitFor { listener.settings.set(ListenChoices.voiceOf(work), Voice.Phone) }
        val first = told { play(work) }.filterNotNull().first { it.sentence != null }
        assertThat(first.atMillis.toDouble() / first.ofMillis!!).isWithin(0.03).of(0.5)
    }

    @Test
    fun `a chapter is found again once the server knows how long all are`() {
        listener.server.minutes = null
        val work = listener.book(FoundFile("epub"))
        val voice = Voice.Server("home", "anna")
        play(work, voice)
        player.seek(now.chapters[1].atMillis)
        pause(work)
        player.stop()
        listener.server.minutes = 31
        waitFor { listener.narrations.of(work).first { it?.chapters?.first()?.minutes == 31 } }
        player.play(work)
        soon("the book") { listener.now?.ofMillis == 93 * 60_000L }
        assertThat(now.chapterIndex).isEqualTo(1)
    }

    @Test
    fun `what is told of a voice never jumps while another takes over, nor when it stops`() {
        val copies = arrayOf(FoundFile("m4b", saved = audio("short.m4a").path), text(words(40)))
        val work = listener.book(*copies, source = "phone")
        play(work, atMillis = 15_000)
        val told = told {
            play(work, Voice.Phone)
            play(work, Voice.Narrator(waitFor { listener.database.books().copies(work) }.first { it.isAudio }.id))
            play(work, Voice.Phone)
            player.stop()
        }
        assertThat(told.filter { it?.ofMillis != null }.map { it!!.atMillis }.min()).isGreaterThan(14_000)
        assertThat(told.map { it?.sentence }).doesNotContain("epubcfi(/6/2!/4,/2/2/1:0,/2/2/1:7)")
    }

    @Test
    fun `a pause while a book is being opened is kept`() {
        play(listener.recording())
        val ready = CompletableDeferred<Unit>()
        listener.server.opened = {
            ready.await()
            Opened.Here(audio("short.mp3").path)
        }
        val other = listener.book(FoundFile("mp3"), title = "Other")
        player.play(other, atMillis = 12_000)
        soon("the other book") { now.work == other }
        player.pause()
        ready.complete(Unit)
        soon("the file") { now.ofMillis != null }
        listener.hear(200)
        assertThat(now.paused).isTrue()
        assertThat(player.deck.player.playWhenReady).isFalse()
        soon("the place") { listener.place(other, PlaceKind.Audio)?.at == "12000" }
    }

    @Test
    fun `the phone reads a book whatever way its language is written`() {
        mapOf("eng" to "One", "en-US" to "Two", "EN" to "Three").forEach { (language, title) ->
            play(listener.book(text(words(4)), title = title, language = language, source = "phone"))
            assertThat(now.problem).isNull()
        }
    }

    @Test
    fun `says what to do when a book can't be heard`() {
        fun problemWith(work: Long): String {
            player.play(work)
            soon("a problem") {
                listener.hear(20)
                listener.now?.let { it.work == work && it.paused } == true
            }
            return checkNotNull(now.problem)
        }

        val broken = File(listener.context.cacheDir, "broken.mp3").apply { writeText("Not a sound") }
        assertThat(problemWith(listener.book(FoundFile("mp3", saved = broken.path), title = "A")))
            .contains("can't be played")
        assertThat(
            problemWith(listener.book(FoundFile("mobi", saved = broken.path), title = "B", source = "phone"))
        ).contains("EPUB and FB2")
        assertThat(problemWith(listener.book(FoundFile("mp3"), title = "C"))).contains("can't be reached")
        listener.speech.fails = true
        assertThat(
            problemWith(listener.book(text(words(4)), title = "D", source = "phone"))
        ).contains("Choose another voice")
        assertThat(
            problemWith(listener.book(text(words(4)), title = "E", language = "fr", source = "phone"))
        ).contains("no voice for French")
        val gone = "content://books/1"
        shadowOf(listener.context.contentResolver)
            .registerInputStreamSupplier(Uri.parse(gone)) { throw SecurityException("no permission") }
        val taken = listener.book(FoundFile("epub", saved = gone), title = "F", source = "phone")
        assertThat(problemWith(taken)).contains("isn't where it was")
    }

    @Test
    fun `an online voice gets no text unless the reader lets it have that`() {
        listener.speech.all = listOf(PhoneVoice("en-net", Locale.UK, offline = false, quality = 300))
        val work = listener.book(text(words(40)), source = "phone")
        player.play(work)
        soon("a problem") { listener.now?.problem != null }
        assertThat(now.problem).contains("online")
        assertThat(listener.speech.said).isEmpty()

        waitFor { listener.settings.set(Choices.AiOutside, true) }
        play(work)
        assertThat(listener.speech.said).isNotEmpty()

        // From one sentence to the next, also in the middle of a book.
        waitFor { listener.settings.set(Choices.AiOutside, false) }
        waitFor { delay(200) }
        val said = listener.speech.said.size
        soon("the end of it") {
            listener.hear(20)
            now.paused
        }
        assertThat(listener.speech.said).hasSize(said)
    }

    @Test
    fun `another voice of the phone goes on with the next sentence`() {
        fun voice(name: String) = PhoneVoice(name, Locale.UK, offline = true, quality = 300)
        fun choose(id: String) = waitFor { listener.settings.set(ListenChoices.voiceFor("en"), id) }
        fun hearUntil(what: String, isSo: () -> Boolean) = soon(what) {
            listener.hear(20)
            isSo()
        }
        listener.speech.all = listOf(voice("one"), voice("two"))
        val work = listener.book(text(words(40)), source = "phone")
        play(work)
        hearUntil("some sentences ahead") { listener.speech.by["Word 3."] == "one" }

        // In a pause, so that the voice doesn't go on meanwhile.
        player.pause()
        val heard = player.deck.piece
        choose("phone two")
        hearUntil("the other voice") {
            (1..3).all { listener.speech.by["Word ${player.deck.piece + it}."] == "two" }
        }
        // What was heard isn't said again. Paused right at its end, the next one is there already.
        assertThat(listener.speech.by["Word $heard."]).isEqualTo("one")
        val piece = player.deck.piece
        assertThat(now.finished).isFalse()
        player.resume()
        hearUntil("a later sentence") { player.deck.piece > piece }
        assertThat(now.problem).isNull()

        // A voice of a server is for another time: this one goes on.
        choose("server home anna")
        val later = player.deck.piece + 8
        hearUntil("a much later sentence") { listener.speech.by["Word $later."] != null }
        assertThat(listener.speech.by["Word $later."]).isEqualTo("two")
    }

    @Test
    fun `a chosen voice that may not have the text any more isn't taken in the middle of a book`() {
        listener.speech.all = listOf("net", "one")
            .map { PhoneVoice(it, Locale.UK, offline = it == "one", quality = 300) }
        waitFor { listener.settings.set(ListenChoices.voiceFor("en"), "phone net") }
        play(listener.book(text(words(40)), source = "phone"))
        soon("a later sentence") {
            listener.hear(20)
            now.problem != null || player.deck.piece > 8
        }
        assertThat(now.problem).isNull()
    }

    @Test
    fun `a lost connection is waited for, and the voice goes on from there`() {
        listener.server.opened = { Opened.Here(audio("short.m4a").path) }
        val work = listener.book(FoundFile("m4b"))
        play(work, atMillis = 12_000)
        // As when the file can't be fetched any further.
        player.stop()
        val port = ServerSocket(0).use { it.localPort }
        listener.server.opened = {
            Opened.There(HttpUrl.Builder().scheme("http").host("127.0.0.1").port(port).build())
        }
        player.play(work)
        soon("the message") {
            listener.hear(20)
            listener.now?.problem != null
        }
        assertThat(now.problem).contains("No connection")
        assertThat(now.paused).isFalse()
        assertThat(now.atMillis).isWithin(100).of(12_000)

        MockWebServer().use { server ->
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest) =
                    MockResponse.Builder().body(Buffer().write(audio("short.m4a").readBytes())).build()
            }
            server.start(port)
            val first = told {
                soon("the sound") {
                    listener.hear(100)
                    player.deck.player.isPlaying
                }
            }.filterNotNull().first { it.problem == null }
            assertThat(first.atMillis).isWithin(500).of(12_000)
        }
    }

    @Test
    fun `a server's voice reads chapter by chapter, the next one made in time`() {
        val work = listener.book(FoundFile("epub"))
        val voice = Voice.Server("home", "anna")
        play(work, voice)
        assertThat(now.voice).isEqualTo(voice)
        assertThat(now.chapters.map { it.title }).containsExactly("Chapter 1", "Chapter 2", "Chapter 3")
        soon("the next chapter") { 2 in listener.server.made }

        // The minutes a server names are rounded: the sound of this one lasts half as long.
        player.seek(60_000 + 30_000)
        soon("the sound") {
            listener.hear(20)
            player.deck.player.isPlaying && player.deck.piece == 1
        }
        assertThat(player.deck.player.currentPosition).isWithin(1_500).of(15_000)
    }

    @Test
    fun `the phone's own controls see chapters`() {
        play(listener.recording(), atMillis = 12_000)
        val seen = SessionPlayer(player)
        assertThat(seen.mediaItemCount).isEqualTo(3)
        assertThat(seen.currentMediaItemIndex).isEqualTo(1)
        assertThat(seen.duration).isEqualTo(10_000)
        assertThat(seen.contentPosition).isWithin(200).of(2_000)
        assertThat(seen.mediaMetadata.title).isEqualTo("Середина")
        assertThat(seen.playbackState).isEqualTo(SoundPlayer.STATE_READY)

        seen.seekToNext()
        assertThat(now.atMillis).isWithin(200).of(27_000)
        seen.seekTo(0, 1_000)
        assertThat(now.atMillis).isEqualTo(1_000)
        seen.pause()
        assertThat(now.paused).isTrue()
        seen.stop()
        assertThat(listener.now).isNull()
    }

    private companion object {
        const val Eighty = "epubcfi(/6/4!/4/2/1:0)"
    }
}
