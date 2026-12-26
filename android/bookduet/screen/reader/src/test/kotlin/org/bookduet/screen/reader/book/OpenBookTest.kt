package org.bookduet.screen.reader.book

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import org.bookduet.library.Choices
import org.bookduet.library.PageColours
import org.bookduet.screen.reader.OneReader
import org.bookduet.screen.reader.TestPage
import org.bookduet.screen.reader.TestPage.Companion.cfi
import org.bookduet.screen.reader.book.BookNow.Stage
import org.bookduet.screen.reader.file.Why
import org.bookduet.screen.reader.look.PageChoices
import org.bookduet.screen.reader.page.Bounds
import org.bookduet.screen.reader.page.FromPage
import org.bookduet.screen.reader.page.ToPage
import org.bookduet.screen.reader.settle
import org.bookduet.screen.reader.soon
import org.bookduet.screen.reader.waitFor
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OpenBookTest {
    private val reader = OneReader()
    private val now get() = book.state.value
    private lateinit var book: OpenBook

    @After
    fun close() = reader.close()

    private fun read(work: Long, wide: Boolean = false, copy: Long? = null, at: String? = null) {
        book = reader.read(work, wide, copy, at)
        soon("the page") { now.stage == Stage.Open && now.length?.characters == 180_000 && now.spot != null }
    }

    private val words = FromPage.Selected(cfi(0.5), "слово", Bounds(0.0, 0.0, 1.0, 1.0))

    @Test
    fun `a note is there at once, also when the reader leaves before the page knows where`() {
        val work = reader.book("town.epub")
        read(work)
        reader.page.knowsWhere = false
        book.marks.highlight(words, 0, "a note")
        reader.desk.putBack(work)
        soon("the note") { reader.marks(work).singleOrNull()?.note == "a note" }
    }

    @Test
    fun `a note gets its own place, not that of the page it was made on`() {
        val work = reader.book("town.epub")
        read(work)
        book.marks.highlight(words, 0)
        soon("its place") { reader.marks(work).singleOrNull()?.fraction == 0.5 }
        assertThat(reader.marks(work).single().page).isEqualTo(51)
    }

    @Test
    fun `a bookmark that comes back is news for the servers`() {
        val work = reader.book("town.epub")
        read(work)
        waitFor { book.marks.toggleBookmark() }
        val made = reader.marks(work).single()
        reader.put(made.copy(sent = true))
        reader.page.say(FromPage.Moved(cfi(0.0), 0.01, 0, page = 1, pages = 100, bookmarkIds = listOf(made.id)))
        soon("the bookmark on the page") { now.spot?.bookmarks == listOf(made.id) }
        reader.clock.now += 1_000
        val undo = waitFor { book.marks.toggleBookmark() }
        assertThat(reader.marks(work)).isEmpty()
        reader.clock.now += 1_000
        waitFor { undo.undo() }
        assertThat(reader.marks(work).single().sent).isFalse()
        assertThat(reader.marks(work).single().changedAt).isEqualTo(reader.clock.now)
    }

    @Test
    fun `two pages of pictures stay as they are when only the colours change`() {
        reader.newPage = { TestPage(ApplicationProvider.getApplicationContext(), sections = 9, fixed = true) }
        read(reader.book("town.cbz"), wide = true)
        assertThat(now.columns).isEqualTo(2)
        listOf(PageColours.White, PageColours.Black).forEach { colours ->
            val before = reader.page.all<ToPage.Restyle>().size
            waitFor { reader.settings.set(Choices.PageInLight, colours) }
            soon("the new colours") { reader.page.all<ToPage.Restyle>().size > before }
        }
        settle()
        assertThat(reader.pages.sumOf { it.all<ToPage.Open>().size }).isEqualTo(1)
        assertThat(now.columns).isEqualTo(2)
    }

    @Test
    fun `pictures are laid out again when there is room for one page only`() {
        reader.newPage = { TestPage(ApplicationProvider.getApplicationContext(), sections = 9, fixed = true) }
        read(reader.book("town.cbz"), wide = true)
        reader.show(book, wide = false)
        soon("another layout") { reader.pages.sumOf { it.all<ToPage.Open>().size } == 2 }
        assertThat(reader.page.all<ToPage.Style>().first().columns).isEqualTo(1)
    }

    @Test
    fun `a page that Android took comes back where the reader was`() {
        read(reader.book("town.epub"))
        reader.page.turn(0.3)
        soon("the turn") { now.spot?.cfi == cfi(0.3) }
        reader.page.die()
        soon("another page") { reader.page.all<ToPage.Open>().singleOrNull()?.cfi == cfi(0.3) }
        soon("the place") { now.spot?.cfi == cfi(0.3) }
        reader.page.die()
        soon("a third") { reader.pages.size == 3 }
        settle()
        assertThat(now.stage).isEqualTo(Stage.Open)
    }

    @Test
    fun `pages that Android takes in the background say nothing about the book`() {
        read(reader.book("town.epub"))
        reader.page.turn(0.3)
        soon("the turn") { now.spot?.cfi == cfi(0.3) }
        book.leave()
        var isLaidOut = false
        reader.newPage = { TestPage(ApplicationProvider.getApplicationContext(), isLaidOut = isLaidOut) }
        repeat(3) {
            reader.page.die()
            settle(millis = 50)
        }
        assertThat(now.stage).isNotInstanceOf(Stage.Failed::class.java)
        isLaidOut = true
        reader.show(book, wide = false)
        soon("another page") { now.stage == Stage.Open && reader.page.all<ToPage.Open>().single().cfi == cfi(0.3) }
        assertThat(reader.pages).hasSize(2)
    }

    @Test
    fun `a leap made while there is no page is made on the next one`() {
        read(reader.book("town.epub"))
        book.leave()
        reader.page.die()
        settle(millis = 50)
        book.leap(OpenBook.To.Fraction(0.6))
        reader.show(book, wide = false)
        soon("the leap") { now.spot?.cfi == cfi(0.6) }
    }

    @Test
    fun `a book the page can't bear is given up`() {
        reader.newPage = {
            object : TestPage(ApplicationProvider.getApplicationContext()) {
                override fun tell(message: ToPage) {
                    if (message is ToPage.Open) die() else super.tell(message)
                }
            }
        }
        book = reader.read(reader.book("town.epub"))
        soon("the end of it") { now.stage == Stage.Failed(Why.Damaged) }
        assertThat(reader.pages.size).isEqualTo(2)
    }

    @Test
    fun `who is led to a place elsewhere in the book finds the way back`() {
        val work = reader.book("town.epub")
        reader.leaveOff(work, 0.7)
        read(work, at = cfi(0.1))
        soon("the way back") { now.wayBack?.fraction == 0.7 }
        book.goBack()
        soon("the old place") { now.spot?.cfi == cfi(0.7) }
        assertThat(now.wayBack).isNull()
    }

    @Test
    fun `there is no way back to the page one is on, nor for who wasn't in the book`() {
        val work = reader.book("town.epub")
        reader.leaveOff(work, 0.1)
        read(work, at = cfi(0.1))
        settle()
        assertThat(now.wayBack).isNull()
        read(reader.book("town.fb2", title = "Другой"), at = cfi(0.1))
        settle()
        assertThat(now.wayBack).isNull()
    }

    @Test
    fun `a book that is open has a way back too`() {
        val work = reader.book("town.epub")
        read(work)
        reader.page.turn(0.6)
        soon("the turn") { now.spot?.cfi == cfi(0.6) }
        read(work, at = cfi(0.1))
        soon("the way back") { now.wayBack?.at == cfi(0.6) }
    }

    private fun isAskedOf(fraction: Double) = now.elsewhere?.fraction == fraction

    private fun neverAsked() {
        settle()
        assertThat(now.elsewhere).isNull()
    }

    private fun closed(work: Long) {
        settle()
        reader.desk.putBack(work)
    }

    @Test
    fun `the tablet is asked about, though the book was opened here since`() {
        val work = reader.book("town.epub")
        reader.leaveOff(work, 0.1)
        // Offline, and nothing is read.
        read(work)
        soon("the place") { reader.place(work)!!.seenAt > 1 }
        closed(work)
        reader.tablet(work, 0.5, seenAt = 2)
        read(work)
        soon("the question") { isAskedOf(0.5) }
        // The book is closed without an answer.
        closed(work)
        read(work)
        soon("the question again") { isAskedOf(0.5) }
        book.places.stay()
        closed(work)
        read(work)
        neverAsked()
        reader.tablet(work, 0.6, seenAt = 3)
        soon("another question") { isAskedOf(0.6) }
    }

    @Test
    fun `whoever reads on has answered, and whoever was further here has nothing to answer`() {
        val work = reader.book("town.epub")
        reader.tablet(work, 0.5, seenAt = 1)
        read(work)
        soon("the question") { isAskedOf(0.5) }
        reader.page.turn(0.01)
        soon("the turn") { now.elsewhere == null }
        closed(work)
        read(work)
        neverAsked()
        reader.page.turn(0.7, byHost = true)
        soon("a leap") { reader.place(work)?.at == cfi(0.7) }
        closed(work)
        read(work)
        reader.tablet(work, 0.6, seenAt = 2)
        neverAsked()
        reader.page.turn(0.2, byHost = true)
        soon("the way back") { reader.place(work)?.at == cfi(0.2) }
        closed(work)
        read(work)
        neverAsked()
    }

    @Test
    fun `the same place told with another time is no other question`() {
        val work = reader.book("town.epub")
        reader.tablet(work, 0.5, seenAt = 1)
        read(work)
        soon("the question") { isAskedOf(0.5) }
        book.places.stay()
        reader.tablet(work, 0.5, seenAt = 2)
        neverAsked()
    }

    @Test
    fun `a leap in a book that is still opening has a way back`() {
        val work = reader.book("town.epub")
        reader.leaveOff(work, 0.7)
        val mine = reader.place(work)
        book = reader.desk.take(work)
        book.leap(OpenBook.To.Fraction(0.2), mine)
        read(work)
        soon("the leap") { now.spot?.cfi == cfi(0.2) }
        soon("the way back") { now.wayBack?.fraction == 0.7 }
    }

    @Test
    fun `the way back leads to the page that was read, not to one that was only looked at`() {
        read(reader.book("town.epub"))
        fun leap(to: Double) {
            book.leap(OpenBook.To.Fraction(to))
            soon("the leap") { now.spot?.cfi == cfi(to) }
        }
        reader.page.turn(0.1)
        soon("the turn") { now.spot?.cfi == cfi(0.1) }
        leap(0.6)
        leap(0.62)
        assertThat(now.wayBack?.at).isEqualTo(cfi(0.1))
        reader.page.turn(0.63)
        soon("the turn") { now.spot?.cfi == cfi(0.63) }
        leap(0.8)
        assertThat(now.wayBack?.at).isEqualTo(cfi(0.63))
    }

    @Test
    fun `folding the phone is no leap, and forgets none`() {
        reader.newPage = { TestPage(ApplicationProvider.getApplicationContext(), sections = 9, fixed = true) }
        fun fold(wide: Boolean) {
            val before = reader.pages.size
            reader.show(book, wide)
            soon("another layout") { reader.pages.size > before && now.isMeasured }
        }
        read(reader.book("town.cbz"), wide = true)
        reader.page.turn(0.3)
        soon("the turn") { now.spot?.cfi == cfi(0.3) }
        fold(wide = false)
        reader.page.turn(0.31)
        soon("the turn") { now.spot?.cfi == cfi(0.31) }
        assertThat(now.cameFrom).isNull()
        book.leap(OpenBook.To.Fraction(0.8))
        soon("the leap") { now.spot?.cfi == cfi(0.8) }
        fold(wide = true)
        assertThat(now.cameFrom?.place?.at).isEqualTo(cfi(0.31))
    }

    @Test
    fun `trying again asks for the same copy and place`() {
        val work = reader.book("town.epub", "town.fb2")
        val other = reader.copies(work).single { it.format == "fb2" }.id
        reader.saver.away = true
        book = reader.read(work, copy = other, at = cfi(0.4))
        soon("the failure") { now.stage == Stage.Failed(Why.NoAnswer) }
        reader.saver.away = false
        book.tryAgain()
        soon("the book") { now.stage == Stage.Open }
        assertThat(now.copy?.id).isEqualTo(other)
        assertThat(reader.page.all<ToPage.Open>().single().cfi).isEqualTo(cfi(0.4))
    }

    @Test
    fun `a place that was led to on the second try has a way back too`() {
        val work = reader.book("town.epub")
        reader.leaveOff(work, 0.7)
        reader.saver.away = true
        book = reader.read(work, at = cfi(0.4))
        soon("the failure") { now.stage == Stage.Failed(Why.NoAnswer) }
        reader.saver.away = false
        book.tryAgain()
        soon("the way back") { now.wayBack?.fraction == 0.7 }
    }

    @Test
    fun `only the pages the reader turns count`() {
        val work = reader.book("town.epub")
        read(work)
        soon("the place") { reader.place(work) != null }
        reader.clock.now += 1_000
        reader.page.turn(0.002, userMove = false)
        soon("another layout") { reader.place(work)?.at == cfi(0.002) }
        reader.clock.now += 1_000
        reader.page.turn(0.5, byHost = true)
        soon("a leap") { reader.place(work)?.at == cfi(0.5) }
        assertThat(reader.pagesTurned(work)).isEqualTo(0)
        reader.clock.now += 1_000
        reader.page.turn(0.51)
        soon("a turn") { reader.place(work)?.at == cfi(0.51) }
        soon("the page to count") { reader.pagesTurned(work) == 1 }
    }

    private fun speed() = waitFor { reader.settings.of(PageChoices.Speed).first() }

    /** A hundredth of the book is 1800 characters. */
    private fun turnAfter(millis: Long, to: Double, byHost: Boolean = false) {
        reader.clock.now += millis
        reader.page.turn(to, byHost)
        soon("the turn") { now.spot?.cfi == cfi(to) }
        settle(millis = 50)
    }

    @Test
    fun `the speed is learnt from pages that were read, not from leaps and pauses`() {
        read(reader.book("town.epub"))
        val usual = speed()
        turnAfter(60_000, 0.01)
        turnAfter(60_000, 0.02)
        val faster = speed()
        assertThat(faster).isGreaterThan(usual)
        turnAfter(60_000, 0.04, byHost = true)
        assertThat(speed()).isEqualTo(faster)
        book.rest()
        turnAfter(4 * 60_000, 0.05)
        assertThat(speed()).isEqualTo(faster)
    }
}
