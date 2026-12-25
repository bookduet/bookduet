package org.bookduet.screen.reader.book

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.bookduet.screen.reader.OneReader
import org.bookduet.screen.reader.TestPage.Companion.cfi
import org.bookduet.screen.reader.book.BookNow.Stage
import org.bookduet.screen.reader.page.ToPage
import org.bookduet.screen.reader.settle
import org.bookduet.screen.reader.soon
import org.bookduet.screen.reader.waitFor
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BookVoiceTest {
    private val reader = OneReader()
    private val work = reader.book("town.epub", "town.fb2")
    private lateinit var book: OpenBook

    @After
    fun close() = reader.close()

    private fun read(at: Double = 0.0) {
        book = reader.read(work, at = cfi(at))
        soon("the page") { book.state.value.stage == Stage.Open && isAt(at) }
        soon("the place") { reader.place(work)?.at == cfi(at) }
    }

    private fun isAt(fraction: Double) = book.state.value.spot?.cfi == cfi(fraction)

    private fun says(fraction: Double, paused: Boolean = false) =
        reader.voice.says(work, cfi(fraction), paused = paused)

    private fun hears(fraction: Double, paused: Boolean = false) =
        reader.voice.says(work, null, atMillis = (fraction * 1_000_000).toLong(), paused = paused)

    private fun drawn() = reader.page.all<ToPage.Voice>().lastOrNull()?.cfi

    private fun turnTo(fraction: Double) {
        reader.page.turn(fraction)
        soon("the turn") { isAt(fraction) }
        settle(millis = 50)
    }

    @Test
    fun `a sentence is shown on its page, and the page turns to the next one that isn't on it`() {
        read()
        assertThat(book.voice.isOn.value).isFalse()
        says(0.004)
        soon("the sentence") { drawn() == cfi(0.004) }
        assertThat(book.voice.isOn.value).isTrue()
        settle()
        assertThat(isAt(0.0)).isTrue()
        says(0.012)
        soon("the next page") { isAt(0.012) }
        assertThat(book.voice.isAway.value).isFalse()
    }

    @Test
    fun `a page that a voice turns isn't read, and leaves the place to the voice`() {
        read()
        says(0.004)
        says(0.2)
        soon("the next page") { isAt(0.2) }
        turnTo(0.3)
        settle()
        assertThat(reader.place(work)?.at).isEqualTo(cfi(0.0))
        assertThat(reader.pagesTurned(work)).isEqualTo(0)
    }

    @Test
    fun `the reader can page away and is led back`() {
        read()
        says(0.004)
        soon("the sentence") { drawn() == cfi(0.004) }
        turnTo(0.5)
        soon("being away") { book.voice.isAway.value }
        says(0.012)
        soon("the sentence") { drawn() == cfi(0.012) }
        settle()
        assertThat(isAt(0.5)).isTrue()
        book.voice.comeBack()
        soon("the page of the voice") { isAt(0.012) && !book.voice.isAway.value }
        says(0.034)
        soon("the next page") { isAt(0.034) }
    }

    @Test
    fun `who turns back to the voice goes with it again`() {
        read(0.02)
        says(0.024)
        turnTo(0.5)
        soon("being away") { book.voice.isAway.value }
        turnTo(0.02)
        soon("being back") { !book.voice.isAway.value }
        says(0.034)
        soon("the next page") { isAt(0.034) }
    }

    @Test
    fun `a leap to a chapter leaves the voice too`() {
        read()
        says(0.004)
        soon("the sentence") { drawn() == cfi(0.004) }
        book.go(OpenBook.To.Fraction(0.6))
        soon("being away") { isAt(0.6) && book.voice.isAway.value }
        says(0.012)
        settle()
        assertThat(isAt(0.6)).isTrue()
    }

    /** As from the contents, which cover the page. */
    private fun leapFromAbove(to: Double) {
        book.leave()
        book.leap(OpenBook.To.Fraction(to))
        reader.show(book, wide = false)
        soon("the leap") { isAt(to) }
        settle(millis = 50)
    }

    @Test
    fun `a leap from the contents leaves the voice too`() {
        read()
        says(0.004)
        soon("the sentence") { drawn() == cfi(0.004) }
        leapFromAbove(0.6)
        assertThat(book.voice.isAway.value).isTrue()
        says(0.012)
        settle()
        assertThat(isAt(0.6)).isTrue()
    }

    @Test
    fun `a leap from the contents leaves a narrator who doesn't know the text too`() {
        read()
        hears(0.005)
        leapFromAbove(0.6)
        assertThat(book.voice.isAway.value).isTrue()
        hears(0.012)
        settle()
        assertThat(isAt(0.6)).isTrue()
    }

    @Test
    fun `the way back from a leap goes when the voice has turned a few pages`() {
        read()
        leapFromAbove(0.6)
        assertThat(book.state.value.wayBack).isNotNull()
        listOf(0.602, 0.612, 0.622).forEach { at ->
            says(at)
            soon("the voice") { drawn() == cfi(at) && !book.voice.isAway.value }
            settle(millis = 50)
        }
        assertThat(book.state.value.wayBack).isNotNull()
        says(0.632)
        soon("the third page") { isAt(0.632) }
        assertThat(book.state.value.wayBack).isNull()
    }

    @Test
    fun `who has gone back to the voice needs no other way back`() {
        read()
        says(0.004)
        leapFromAbove(0.6)
        book.voice.comeBack()
        soon("the page of the voice") { isAt(0.004) }
        says(0.02)
        soon("the next page") { isAt(0.02) }
        assertThat(book.state.value.wayBack).isNull()
    }

    @Test
    fun `a narrator who doesn't know the text is followed by how far they are`() {
        read()
        hears(0.005)
        settle()
        assertThat(isAt(0.0)).isTrue()
        hears(0.4)
        soon("as far") { isAt(0.4) }
        val leaps = reader.page.all<ToPage.GoTo>().size
        repeat(4) { hears(0.4 + it / 1000.0) }
        settle()
        assertThat(reader.page.all<ToPage.GoTo>()).hasSize(leaps)
        turnTo(0.7)
        assertThat(book.voice.isAway.value).isTrue()
        hears(0.45)
        settle()
        assertThat(isAt(0.7)).isTrue()
        book.voice.comeBack()
        soon("the narrator") { isAt(0.45) && !book.voice.isAway.value }
    }

    @Test
    fun `a sentence of another copy says only how far it is`() {
        read()
        val other = reader.copies(work).single { it.id != book.state.value.copy?.id }.id
        reader.voice.says(work, cfi(0.9), atMillis = 300_000, copy = other)
        soon("as far") { isAt(0.3) }
        assertThat(drawn()).isNull()
    }

    @Test
    fun `after a pause the first page turned by hand is reading again`() {
        read()
        says(0.004)
        says(0.004, paused = true)
        settle()
        assertThat(book.voice.isOn.value).isTrue()
        reader.clock.now += 1_000
        turnTo(0.01)
        soon("reading") { !book.voice.isOn.value && drawn() == null }
        soon("the place") { reader.place(work)?.at == cfi(0.01) }
        says(0.02)
        soon("listening") { book.voice.isOn.value }
    }

    @Test
    fun `a voice that ends leaves the page as it is`() {
        read()
        says(0.004)
        soon("the sentence") { drawn() == cfi(0.004) }
        reader.voice.now.value = null
        soon("reading") { !book.voice.isOn.value && drawn() == null }
        assertThat(isAt(0.0)).isTrue()
    }

    @Test
    fun `selected words hold the page`() {
        read()
        says(0.004)
        book.voice.hold(true)
        says(0.02)
        settle()
        assertThat(isAt(0.0)).isTrue()
        book.voice.hold(false)
        soon("the voice") { isAt(0.02) }
    }

    @Test
    fun `a page made anew shows the sentence again`() {
        read()
        says(0.004)
        soon("the sentence") { drawn() == cfi(0.004) }
        reader.page.die()
        soon("another page") { reader.pages.size == 2 && drawn() == cfi(0.004) }
    }

    @Test
    fun `while the page isn't on the screen it stays, and catches up later`() {
        read()
        says(0.004)
        soon("the sentence") { drawn() == cfi(0.004) }
        book.leave()
        says(0.5)
        settle()
        assertThat(isAt(0.0)).isTrue()
        reader.show(book, wide = false)
        soon("the voice") { isAt(0.5) }
    }

    private fun tapped(x: Double, y: Double) =
        waitFor { withContext(Dispatchers.Main) { book.voice.otherSentence(x, y) } }

    @Test
    fun `a tap on another sentence tells which, one on this sentence or beside the text doesn't`() {
        read()
        says(0.004)
        soon("the sentence") { drawn() == cfi(0.004) }
        assertThat(tapped(0.5, 0.008)).isEqualTo(cfi(0.008))
        assertThat(tapped(0.5, 0.004)).isNull()
        assertThat(tapped(0.5, 1.0)).isNull()
    }
}
