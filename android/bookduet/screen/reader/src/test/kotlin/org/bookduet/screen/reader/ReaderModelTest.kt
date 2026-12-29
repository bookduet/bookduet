package org.bookduet.screen.reader

import androidx.lifecycle.ViewModelStore
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.bookduet.library.Hearing
import org.bookduet.library.Undo
import org.bookduet.library.WhySilent
import org.bookduet.nav.To
import org.bookduet.screen.reader.TestPage.Companion.cfi
import org.bookduet.screen.reader.book.BookNow.Stage
import org.bookduet.screen.reader.book.OpenBook
import org.bookduet.screen.reader.page.Bounds
import org.bookduet.screen.reader.page.FromPage
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReaderModelTest {
    private val reader = OneReader()
    private val work = reader.book("town.epub")
    private val kept = ViewModelStore()
    private lateinit var model: ReaderModel

    @After
    fun close() {
        kept.clear()
        reader.close()
    }

    private fun read(place: To.Read = To.Read(work), isAnew: Boolean = true) {
        model = ReaderModel(place, isAnew, reader.tools())
        kept.put("model", model)
        reader.show(model.book, wide = false)
        soon("the page") { model.now.value.let { it.stage == Stage.Open && it.spot != null } }
    }

    private fun tap(x: Double, y: Double = 0.008) = reader.page.say(FromPage.Tap(x, y))

    private val asked get() = reader.voice.asked

    @Test
    fun `a highlight that was removed can be brought back`() {
        read()
        model.highlight(FromPage.Selected(cfi(0.003), "слово", Bounds(0.0, 0.0, 0.0, 0.0)))
        soon("the highlight") { model.book.marks.all.value.size == 1 }
        val mark = model.book.marks.all.value.single()
        reader.page.say(FromPage.HighlightTap(mark.id))
        soon("the note") { model.writing != null }
        var undo: Undo? = null
        model.remove(mark) { undo = it }
        assertThat(model.writing).isNull()
        soon("the removal") { undo != null && reader.marks(work).isEmpty() }
        waitFor { undo?.undo() }
        assertThat(reader.marks(work).single().text).isEqualTo("слово")
    }

    @Test
    fun `past the last page the book is finished, also one that was finished long ago`() {
        reader.finishedOnce(work, at = 5)
        read()
        soon("its place") { reader.place(work) != null }
        reader.page.say(FromPage.PastEnd)
        soon("the end") { model.ended }
        val reading = checkNotNull(reader.reading(work))
        assertThat(reading.finishedAt).isEqualTo(5)
        assertThat(reading.finishSaidAt).isEqualTo(reader.clock.millis())
    }

    @Test
    fun `asked to listen, the player starts where it was left`() {
        read(To.Read(work, listen = true))
        assertThat(asked).containsExactly("play $work")
        assertThat(model.book.voice.isOn.value).isTrue()
    }

    @Test
    fun `whether it can be listened to is asked while a screen wants to know`() {
        val why = Hearing.No(WhySilent.Scan)
        reader.aloud.says.value = why
        read()
        assertThat(reader.aloud.asked).isEmpty()
        val watching = CoroutineScope(Dispatchers.Main.immediate).launch { model.hearing.collect {} }
        soon("the answer") { model.hearing.value == why }
        assertThat(reader.aloud.asked).containsExactly(reader.copies(work).single().id)
        watching.cancel()
    }

    @Test
    fun `what is heard already isn't started again`() {
        reader.voice.says(work, cfi(0.0), paused = true)
        read(To.Read(work, listen = true))
        assertThat(asked).isEmpty()
        assertThat(model.book.voice.isOn.value).isTrue()
    }

    @Test
    fun `a mark made while listening is played from its moment, and the text opens where it was read`() {
        reader.leaveOff(work, 0.3)
        read(To.Read(work, at = "90000", listen = true))
        assertThat(asked).containsExactly("play $work 90000")
        assertThat(model.now.value.spot?.cfi).isEqualTo(cfi(0.3))
    }

    @Test
    fun `a mark made in one recording is played in that one, and the text stays the one that was read`() {
        val texts = reader.book("town.epub", "town.fb2", title = "Другой")
        val fb2 = reader.copies(texts).single { it.format == "fb2" }.id
        reader.leaveOff(texts, 0.3, cfi(0.3), copy = fb2)
        read(To.Read(texts, at = "90000", copy = 7, listen = true))
        assertThat(asked).containsExactly("play $texts Narrator(copy=7) 90000")
        assertThat(model.now.value.copy?.id).isEqualTo(fb2)
        model.asked(To.Read(texts, at = "60000", copy = 8, listen = true))
        assertThat(asked.last()).isEqualTo("play $texts Narrator(copy=8) 60000")
        assertThat(model.now.value.copy?.id).isEqualTo(fb2)
    }

    @Test
    fun `a chapter chosen while the player covers the page is read from there`() {
        reader.voice.says(work, cfi(0.0))
        reader.desk.take(work).leap(OpenBook.To.Fraction(0.6))
        read(To.Read(work, listen = true))
        soon("the voice") { asked.toList() == listOf("from ${cfi(0.6)} 0.6") }
        assertThat(model.now.value.spot?.cfi).isEqualTo(cfi(0.6))
    }

    @Test
    fun `asked to show the text of what is heard, the page goes to the voice`() {
        read()
        reader.voice.says(work, cfi(0.004))
        soon("the voice") { model.book.voice.isOn.value }
        reader.page.turn(0.5)
        soon("being away") { model.book.voice.isAway.value }
        reader.voice.says(work, cfi(0.004), paused = true)
        settle(millis = 50)
        model.asked(To.Read(work, listen = true))
        soon("the page of the voice") { model.now.value.spot?.cfi == cfi(0.004) }
        assertThat(model.book.voice.isOn.value).isTrue()
        assertThat(asked).isEmpty()
    }

    @Test
    fun `asked to listen from a place in the text, the voice reads from there`() {
        read(To.Read(work, at = cfi(0.4), listen = true))
        soon("the voice") { asked.toList() == listOf("from ${cfi(0.4)} 0.4") }
    }

    @Test
    fun `the page that is open already goes on with what it is asked for then`() {
        read()
        model.asked(To.Read(work, at = cfi(0.4)))
        soon("the place") { model.now.value.spot?.cfi == cfi(0.4) }
        assertThat(asked).isEmpty()
        model.asked(To.Read(work, listen = true))
        assertThat(asked).containsExactly("play $work")
    }

    @Test
    fun `brought back by Android, the book opens where it was left and nothing starts to speak`() {
        reader.leaveOff(work, 0.3)
        read(To.Read(work, at = cfi(0.6), listen = true), isAnew = false)
        settle(millis = 50)
        assertThat(asked).isEmpty()
        assertThat(model.now.value.spot?.cfi).isEqualTo(cfi(0.3))
    }

    @Test
    fun `asked for the page alone, the voice of this book makes way`() {
        reader.voice.says(work, cfi(0.0))
        read()
        assertThat(asked).containsExactly("pause")
        reader.voice.says(work, cfi(0.0), atMillis = 100, paused = true)
        settle(millis = 50)
        assertThat(model.book.voice.isOn.value).isFalse()
    }

    @Test
    fun `brought back while the voice reads, the page follows it`() {
        reader.voice.says(work, cfi(0.0))
        read(isAnew = false)
        assertThat(asked).isEmpty()
        assertThat(model.book.voice.isOn.value).isTrue()
    }

    @Test
    fun `a tap on another sentence leads the voice there, and one beside the text brings up the controls`() {
        read()
        reader.voice.says(work, cfi(0.004))
        soon("the voice") { model.book.voice.isOn.value }
        tap(0.5)
        soon("the voice") { asked.toList() == listOf("from ${cfi(0.008)} 0.008") }
        assertThat(model.controls).isFalse()
        tap(0.5, y = 1.0)
        soon("the controls") { model.controls }
    }

    @Test
    fun `in a pause a tap brings up the controls`() {
        read()
        reader.voice.says(work, cfi(0.004), paused = true)
        model.book.voice.start()
        settle(millis = 50)
        tap(0.5)
        soon("the controls") { model.controls }
        assertThat(asked).isEmpty()
    }

    @Test
    fun `the large button plays, pauses and goes on`() {
        read()
        model.playOrPause()
        reader.voice.says(work, cfi(0.004))
        soon("the voice") { model.book.voice.playing.value?.paused == false }
        model.playOrPause()
        reader.voice.says(work, cfi(0.004), paused = true)
        soon("the pause") { model.book.voice.playing.value?.paused == true }
        model.playOrPause()
        assertThat(asked).containsExactly("play $work", "pause", "resume").inOrder()
    }
}
