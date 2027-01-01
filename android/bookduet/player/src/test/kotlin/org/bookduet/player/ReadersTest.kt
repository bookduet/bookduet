package org.bookduet.player

import com.google.common.collect.Range
import com.google.common.truth.Truth.assertThat
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import org.bookduet.library.ListenChoices
import org.bookduet.library.Sleep
import org.bookduet.library.Voice
import org.bookduet.sources.Narration
import org.bookduet.store.FoundFile
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.bookduet.testing.sample
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Who reads a book, and from which copy, when the reader hasn't said so just now. */
@RunWith(RobolectricTestRunner::class)
class ReadersTest : PlayerSteps() {
    /** To a page of another copy, once the voice has said where the page is in its own. */
    private fun turnTo(read: Place) = waitFor {
        player.saving?.join()
        listener.database.places().put(read)
    }

    private fun copiesOf(work: Long) = waitFor { listener.database.books().copies(work) }

    @Test
    fun `a voice the server no longer has gives way to another, unless it was asked for`() {
        waitFor { listener.settings.set(ListenChoices.Aloud, ListenChoices.Reader.Server) }
        val work = listener.book(text(words(40)))
        player.play(work, Voice.Server("home", "gone"))
        soon("a problem") {
            listener.hear(20)
            listener.now?.problem != null
        }
        assertThat(now.problem).contains("server's voice can't read this")
        player.stop()
        play(work)
        assertThat(now.voice).isEqualTo(Voice.Server("home", "anna"))
    }

    @Test
    fun `a voice that is gone gives way to another, though some of it is saved`() {
        val work = listener.book(text(words(40)), source = "phone")
        val anna = Voice.Server("home", "anna")
        waitFor {
            listener.settings.set(ListenChoices.voiceOf(work), anna)
            listener.sentences.of(Narrating("home", work, "anna")).save(Narration.Placed("Word 0."))
        }
        // Whether the server takes long to answer, or can't: what is saved is heard.
        listener.server.silent = true
        assertThat(waitFor { listener.readers.of(listener.onShelf(work), asked = null) }.voice).isEqualTo(anna)
        listener.server.silent = false
        listener.server.offline = true
        assertThat(waitFor { listener.readers.of(listener.onShelf(work), asked = null) }.voice).isEqualTo(anna)
        listener.server.offline = false
        listener.server.voices = mapOf("dmitry" to "Дмитрий")
        assertThat(waitFor { listener.readers.of(listener.onShelf(work), asked = null) }.voice).isNotEqualTo(anna)
    }

    @Test
    fun `without a connection the phone reads for the server, and only this once`() {
        waitFor { listener.settings.set(ListenChoices.Aloud, ListenChoices.Reader.Server) }
        val work = listener.book(text(words(40)))
        waitFor { listener.voices.of("en").first { it.all } }
        listener.server.offline = true
        play(work)
        assertThat(now.voice).isEqualTo(Voice.Phone)
        player.stop()

        listener.server.offline = false
        play(work)
        assertThat(now.voice).isEqualTo(Voice.Server("home", "anna"))
    }

    private fun kindle(name: String) = File(listener.context.cacheDir, name)
        .run {
            writeBytes(sample(name))
            FoundFile(extension, saved = path)
        }

    @Test
    fun `the voice reads the copy that the page shows`() {
        val work = listener.book(kindle("alice.mobi"), text(words(40)), source = "phone")
        val (mobi, fb2) = listOf("mobi", "fb2").map { format -> copiesOf(work).first { it.format == format }.id }
        play(work)
        assertThat(now.textOf).isEqualTo(fb2)
        pause(work)
        player.stop()

        val read = Place(work, Place.ThisDevice, PlaceKind.Text, 0.0, "", seenAt = 1, copy = mobi)
        turnTo(read)
        play(work)
        assertThat(now.textOf).isEqualTo(mobi)
    }

    @Test
    fun `a damaged copy is passed over for another`() {
        val broken = File(listener.context.cacheDir, "broken.epub").apply { writeText("PK") }
        play(listener.book(FoundFile("epub", saved = broken.path), text(words(40)), source = "phone"))
        assertThat(now.sentence).isNotNull()
        val gone = FoundFile("epub", saved = "/gone.epub")
        play(listener.book(gone, text(words(40)), title = "Other", source = "phone"))
        assertThat(now.problem).isNull()
    }

    /** The page of a PDF counts pages, and the voice counts letters. */
    @Test
    fun `an exact place in the copy that is read counts, however far the page thinks it is`() {
        val work = listener.book(text(words(40)), source = "phone")
        val copy = copiesOf(work).single().id
        player.playFrom(work, "epubcfi(/6/4!/4/2/6,/1:2,/1:5)", 0.1, copy)
        soon("the book") { listener.now?.ofMillis != null }
        assertThat(now.sentence).isEqualTo("epubcfi(/6/4!/4,/2/6/1:0,/2/6/1:8)")
        pause(work)
        player.stop()

        val at = "epubcfi(/6/4!/4/2/8/1:0)"
        val later = listener.clock.millis() + 60_000
        val read = Place(work, Place.ThisDevice, PlaceKind.Text, 0.1, at, seenAt = later, copy = copy)
        waitFor { listener.database.places().put(read) }
        assertThat(startOf(work)).isEqualTo("epubcfi(/6/4!/4,/2/8/1:0,/2/8/1:8)")
    }

    @Test
    fun `a voice that is gone doesn't start the book over and over`() {
        val work = listener.book(text(words(40)))
        waitFor {
            listener.settings.set(ListenChoices.Aloud, ListenChoices.Reader.Server)
            listener.settings.set(ListenChoices.voiceOf(work), Voice.Narrator(999))
            listener.voices.of("en").first { it.all }
        }
        listener.server.offline = true
        play(work)
        waitFor { delay(300) }
        val piece = player.deck.piece
        soon("the sentences after it") {
            listener.hear(20)
            player.deck.piece > piece + 2
        }
        assertThat(now.voice).isEqualTo(Voice.Phone)
    }

    @Test
    fun `the phone reads only for now, also when it has to be asked twice`() {
        waitFor { listener.settings.set(ListenChoices.Aloud, ListenChoices.Reader.Server) }
        val work = listener.book(FoundFile("fb2"))
        waitFor { listener.voices.of("en").first { it.all } }
        listener.server.offline = true
        player.play(work)
        soon("a problem") { listener.now?.problem != null }
        player.resume()
        soon("the same problem") { listener.now?.problem != null }
        assertThat(waitFor { listener.settings.of(ListenChoices.voiceOf(work)).first() }).isNull()
    }

    @Test
    fun `a server reads what the phone has no voice for any more`() {
        val work = listener.book(text(words(40)), language = "fr")
        waitFor { listener.settings.set(ListenChoices.voiceOf(work), Voice.Phone) }
        play(work)
        assertThat(now.voice).isEqualTo(Voice.Server("home", "anna"))
    }

    @Test
    fun `the voice goes to another copy with the page`() {
        val work = listener.book(kindle("alice.mobi"), text(words(40)), source = "phone")
        val (mobi, fb2) = listOf("mobi", "fb2").map { format -> copiesOf(work).first { it.format == format }.id }
        play(work)
        assertThat(now.textOf).isEqualTo(fb2)
        pause(work)

        val later = listener.clock.millis() + 60_000
        val read = Place(work, Place.ThisDevice, PlaceKind.Text, 0.5, "", seenAt = later, copy = mobi)
        turnTo(read)
        soon("the place") { player.readTo?.copy == mobi }
        player.resume()
        soon("the other copy") { now.textOf == mobi && now.ofMillis != null }
        player.playFrom(work, "epubcfi(/6/4!/4/2/6/1:0)", 0.5, fb2)
        soon("the first copy") { now.textOf == fb2 }
    }

    @Test
    fun `a sentence is said in the copy it was asked for in, though the page was in another`() {
        val work = listener.book(kindle("alice.mobi"), text(words(40)), source = "phone")
        val (mobi, fb2) = listOf("mobi", "fb2").map { format -> copiesOf(work).first { it.format == format }.id }
        play(work)
        pause(work)
        val read = Place(work, Place.ThisDevice, PlaceKind.Text, 0.5, "", seenAt = 1, copy = mobi)
        turnTo(read)
        soon("the place") { player.readTo?.copy == mobi }

        val all = told {
            player.playFrom(work, "epubcfi(/6/4!/4/2/40/1:0)", 1.0, fb2)
            waitFor { delay(300) }
        }
        assertThat(all.map { it?.ofMillis }).doesNotContain(null)
        assertThat(now.textOf).isEqualTo(fb2)
        assertThat(now.sentence).isEqualTo("epubcfi(/6/4!/4,/2/40/1:0,/2/40/1:8)")
    }

    @Test
    fun `the sleep timer can be turned off when the voice can't be reached`() {
        val work = listener.book(text(words(40)))
        play(work, Voice.Phone)
        player.sleep(Sleep.EndOfChapter)
        listener.server.offline = true
        player.play(work, Voice.Server("home", "anna"))
        soon("a problem") {
            listener.hear(20)
            now.problem != null
        }
        assertThat(now.sleep).isEqualTo(Sleep.EndOfChapter)
        player.sleep(null)
        assertThat(now.sleep).isNull()
    }

    @Test
    fun `the sleep timer goes on in another copy, but not in another book`() {
        val work = listener.book(kindle("alice.mobi"), text(words(40)), source = "phone")
        val mobi = copiesOf(work).first { it.format == "mobi" }.id
        play(work)
        player.sleep(Sleep.EndOfChapter)
        pause(work)
        val later = listener.clock.millis() + 60_000
        val read = Place(work, Place.ThisDevice, PlaceKind.Text, 0.5, "", seenAt = later, copy = mobi)
        turnTo(read)
        soon("the place") { player.readTo?.copy == mobi }
        player.resume()
        soon("the other copy") { now.textOf == mobi && now.ofMillis != null }
        val chapter = now.chapterIndex
        soon("the end of the chapter") {
            listener.hear(20)
            now.paused
        }
        val end = now.chapters.getOrNull(chapter + 1)?.atMillis ?: now.ofMillis!!
        // It goes back a little for the next time. On a busy machine it stops late, but far from the next end.
        assertThat(now.atMillis).isIn(Range.closed(end - 6_000, end + 10_000))

        play(work)
        player.sleep(Sleep.EndOfChapter)
        play(listener.book(text(words(40)), title = "Other", source = "phone"))
        assertThat(now.sleep).isNull()
    }
}
