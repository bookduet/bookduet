package org.bookduet.player

import androidx.media3.common.Player as SoundPlayer
import com.google.common.truth.Truth.assertThat
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.flow.first
import org.bookduet.library.Here
import org.bookduet.library.ListenChoices
import org.bookduet.library.Progress
import org.bookduet.library.Sleep
import org.bookduet.library.Voice
import org.bookduet.sources.Opened
import org.bookduet.store.FoundFile
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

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
        play(work)
        assertThat(now.voice).isEqualTo(Voice.Phone)
        assertThat(now.sentence).isEqualTo("epubcfi(/6/2!/4,/2/2/1:0,/2/2/1:7)")
        // No sound comes out here, so how long each sentence takes says nothing.
        soon("another sentence") {
            listener.hear(20)
            now.sentence != "epubcfi(/6/2!/4,/2/2/1:0,/2/2/1:7)"
        }
        val said = listener.speech.said.toList()
        assertThat(said).containsAtLeast("Word 0.", "Word 1.", "Word 2.").inOrder()
        player.pause()
        val start = checkNotNull(now.sentence).replace("/4,/", "/4/").substringBefore(',')
        soon("the place in the text") { listener.place(work, PlaceKind.Text)?.at?.dropLast(1) == start }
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
        play(work)
        assertThat(now.sentence).isEqualTo("epubcfi(/6/4!/4,/2/6/1:0,/2/6/1:8)")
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
        play(work, Voice.Phone)
        soon("the other voice") { now.sentence != null }
        assertThat(now.atMillis.toDouble() / now.ofMillis!!).isWithin(0.03).of(0.5)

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
    }

    @Test
    fun `a lost connection is waited for`() {
        var there = false
        listener.server.opened = { Opened.Here(audio("short.m4a").path) }
        val work = listener.book(FoundFile("m4b"))
        play(work, atMillis = 12_000)
        // As when the file can't be fetched any further.
        player.stop()
        listener.server.opened = {
            Opened.There(okhttp3.HttpUrl.Builder().scheme("http").host("127.0.0.1").port(if (there) 1 else 1).build())
        }
        player.play(work)
        soon("the message") {
            listener.hear(20)
            listener.now?.problem != null
        }
        assertThat(now.problem).contains("No connection")
        assertThat(now.paused).isFalse()
        assertThat(now.atMillis).isWithin(100).of(12_000)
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
}
