package org.bookduet.screen.reader.book

import org.bookduet.screen.reader.OneReader
import org.bookduet.screen.reader.page.ToPage
import org.bookduet.screen.reader.soon
import org.bookduet.screen.reader.waitFor
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TwoPagesTest {
    private val reader = OneReader()
    private val work = reader.book("town.epub")
    private val other = reader.book("town.fb2", title = "Другой город")

    @After
    fun close() = reader.close()

    private fun OpenBook.choose(two: Boolean, scope: TwoPages.For) = waitFor { twoPages.choose(two, scope) }

    private fun OpenBook.has(columns: Int) {
        soon("$columns columns") {
            state.value.stage == BookNow.Stage.Open && state.value.columns == columns &&
                reader.page.all<ToPage.Style>().last().columns == columns
        }
    }

    private fun readAnew(work: Long, wide: Boolean = true): OpenBook {
        reader.desk.putBack(work)
        return reader.read(work, wide)
    }

    @Test
    fun `an unfolded phone shows two pages until it is folded`() {
        val book = reader.read(work, wide = true)
        book.has(columns = 2)
        reader.show(book, wide = false)
        book.has(columns = 1)
    }

    @Test
    fun `a choice for now ends with the book`() {
        val book = reader.read(work, wide = true)
        book.choose(false, TwoPages.For.Now)
        book.has(columns = 1)
        readAnew(work).has(columns = 2)
    }

    @Test
    fun `a choice for this book stays with it alone`() {
        reader.read(work, wide = true).choose(false, TwoPages.For.Book)
        readAnew(work).has(columns = 1)
        reader.read(other, wide = true).has(columns = 2)
    }

    @Test
    fun `a choice for all books counts for this one too, whatever was chosen for it`() {
        val book = reader.read(work, wide = true)
        book.choose(true, TwoPages.For.Book)
        book.choose(false, TwoPages.For.All)
        book.has(columns = 1)
        reader.read(other, wide = true).has(columns = 1)
    }
}
