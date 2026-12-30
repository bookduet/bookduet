package org.bookduet.sharing

import com.google.common.truth.Truth.assertThat
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.bookduet.library.history.FoundSitting
import org.bookduet.library.history.KnownPast
import org.bookduet.library.history.SourceHistory
import org.bookduet.server.SharedBook
import org.bookduet.sources.SourceProblem
import org.bookduet.store.Import
import org.bookduet.store.Match
import org.bookduet.store.Other
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SharedHistoriesTest : WithWebsite() {

    private fun there(id: Long) = website.histories.getValue(id).books.map { it.title }.sorted()

    @Test
    fun `one that only one side has comes to the other, and nothing more is asked`() = runBlocking<Unit> {
        val whole = book("Emma").copy(
            isbn = "9785170800001",
            series = "Novels",
            startedOn = LocalDate.of(2025, 5, 1),
            finishedOn = LocalDate.of(2025, 5, 3),
            stars = 4.5,
            minutes = 50,
            genres = listOf("Classics"),
            sittings = listOf(FoundSitting(1_746_100_000_000, 1_746_103_600_000, 3_000_000))
        )
        bring(whole, book("Persuasion"))
        val id = website.bring(there("Sanditon", format = "goodreads"))
        assertThat(share()).containsAtLeast("history $id", "begin")
        assertThat(website.histories.getValue(2).run { format to buys }).isEqualTo("kindle" to false)
        assertThat(website.histories.getValue(2).books).contains(
            SharedBook(
                "Emma", "Jane Austen", finished = true, opened = true, forChildren = false, counts = true,
                genres = listOf("Classics"),
                sittings = listOf(SharedBook.Sitting(1_746_100_000_000, 1_746_103_600_000, 3_000_000, false)),
                isbn = "9785170800001", series = "Novels", startedOn = "2025-05-01", finishedOn = "2025-05-03",
                stars = 4.5, minutes = 50
            )
        )
        val taken = imports().single { it.format == "goodreads" }
        assertThat(taken.done to titles(taken.id)).isEqualTo(true to listOf("Sanditon"))
        settle()
    }

    @Test
    fun `the same history that both brought is one, with the books of either`() = runBlocking<Unit> {
        val import = bring(book("Emma").copy(stars = 5.0), book("Persuasion"), book("Lady Susan"))
        val id = website.bring(there("Emma", "Persuasion", "Sanditon"))
        val other = website.bring(there("Quite", "Another", "History"))
        settle()
        val all = listOf("Emma", "Lady Susan", "Persuasion", "Sanditon")
        assertThat(there(id)).isEqualTo(all)
        assertThat(titles(import)).isEqualTo(all)
        assertThat(website.histories.getValue(id).books.first { it.title == "Emma" }.stars).isEqualTo(5.0)
        assertThat(website.histories.keys).containsExactly(id, other)
        assertThat(imports()).hasSize(2)
    }

    @Test
    fun `a change goes to the other side as it is, and of two changes none is lost`() = runBlocking<Unit> {
        val import = bring(book("Emma"), book("Persuasion"))
        settle()
        website.histories[1] = there("Emma", "Sanditon")
        assertThat(share()).contains("history 1")
        assertThat(titles(import)).containsExactly("Emma", "Sanditon")

        bring(book("Emma"), book("Sanditon"), book("Lady Susan"))
        assertThat(share()).contains("keep 1")
        assertThat(there(1)).containsExactly("Emma", "Lady Susan", "Sanditon")

        website.histories[1] = there("Emma", "Lady Susan", "Sanditon", "Persuasion")
        bring(book("Emma"), book("Sanditon"), book("Lady Susan"), book("Love and Freindship"))
        settle()
        val all = listOf("Emma", "Lady Susan", "Love and Freindship", "Persuasion", "Sanditon")
        assertThat(there(1)).isEqualTo(all)
        assertThat(titles(import)).isEqualTo(all)
    }

    @Test
    fun `of a book that both know the phone says first, and both had their hours`() = runBlocking<Unit> {
        val hour = 3_600_000L
        val at = 1_746_100_000_000
        bring(book("Emma").copy(stars = 5.0, sittings = listOf(FoundSitting(at, at + hour, hour))))
        website.bring(
            there("Emma").run {
                val hours = listOf(at + hour / 2, at + 5 * hour).map { SharedBook.Sitting(it, it + hour, hour, false) }
                copy(books = books.map { it.copy(stars = 2.0, series = "Novels", sittings = hours) })
            }
        )
        settle()
        val both = website.histories.getValue(1).books.single()
        assertThat(both.stars to both.series).isEqualTo(5.0 to "Novels")
        assertThat(both.sittings.map { it.startedAt }).containsExactly(at, at + 5 * hour)
        assertThat(phone.histories.known(imports().single().id).single().shared()).isEqualTo(both)
    }

    @Test
    fun `taken out on one side it is gone on the other`() = runBlocking<Unit> {
        val import = bring(book("Emma"))
        bring(book("Persuasion"), format = "goodreads")
        settle()
        phone.histories.remove(import)
        settle()
        assertThat(website.removed).hasSize(1)
        assertThat(website.histories.values.single().format).isEqualTo("goodreads")
        website.takeOut(website.histories.keys.single())
        settle()
        assertThat(imports()).isEmpty()
        assertThat(website.histories).isEmpty()
    }

    @Test
    fun `a phone that was set up from a copy, and a server that lost all, take nothing away`() = runBlocking<Unit> {
        val import = bring(book("Emma"), book("Persuasion"))
        settle()
        // The copy has the same history under another number.
        phone.histories.remove(import)
        bring(book("Emma"), book("Persuasion"), book("Sanditon"))
        settle()
        assertThat(there(1)).containsExactly("Emma", "Persuasion", "Sanditon")
        assertThat(website.removed).isEmpty()

        website.histories.clear()
        settle()
        assertThat(there(2)).containsExactly("Emma", "Persuasion", "Sanditon")
        website.histories.clear()
        website.reader = "new"
        settle()
        assertThat(imports()).hasSize(1)
        assertThat(website.histories).hasSize(1)
    }

    @Test
    fun `changed there while it was told, it waits for the next time`() = runBlocking<Unit> {
        bring(book("Emma"))
        settle()
        bring(book("Emma"), book("Persuasion"))
        website.meanwhile = { if (it == "keep 1") website.histories[1] = there("Emma", "Sanditon") }
        assertThat(share(isDone = false)).contains("keep 1")
        website.meanwhile = {}
        settle()
        assertThat(there(1)).containsExactly("Emma", "Persuasion", "Sanditon")
        assertThat(titles(imports().single().id)).containsExactly("Emma", "Persuasion", "Sanditon")
    }

    @Test
    fun `what the reader brings while theirs is on its way isn't lost`() = runBlocking<Unit> {
        bring(book("Emma"))
        settle()
        website.histories[1] = there("Emma", "Sanditon")
        website.meanwhile = { if (it == "history 1") bring(book("Emma"), book("Persuasion")) }
        val _ = share()
        website.meanwhile = {}
        settle()
        assertThat(there(1)).containsExactly("Emma", "Persuasion", "Sanditon")
    }

    @Test
    fun `leaves out what isn't used yet, what was liked at the start and what a server told`() = runBlocking<Unit> {
        phone.histories.bring("kindle", "Kindle.zip", listOf(book("Emma")))
        bring(book("Persuasion"), format = SourceHistory.Format)
        phone.database.imports().start(Import(format = Import.Liked, from = "", at = 1, done = true))
        settle()
        assertThat(website.histories).isEmpty()
    }

    @Test
    fun `what was said of single books is one history on both sides`() = runBlocking<Unit> {
        val _ = phone.said.rate(Other(key = "w1", title = "Emma", author = "Jane Austen"), 4)
        val _ = phone.said.refuse(Other(key = "w2", title = "Persuasion", author = "Jane Austen"))
        website.said = there("Sanditon", format = Import.Said)
        settle()
        assertThat(website.said.books.map { it.title to it.stars }).containsExactly("Emma" to 4.0, "Sanditon" to null)
        assertThat(website.histories).isEmpty()
        val import = imports().single()
        // That one isn't for the reader goes with the stars, and stays meanwhile.
        assertThat(titles(import.id)).containsExactly("Emma", "Persuasion", "Sanditon")
        assertThat(phone.said.refused.first()).hasSize(1)
    }

    @Test
    fun `nothing said on either side makes no history of it`() = runBlocking<Unit> {
        settle()
        assertThat(imports()).isEmpty()
        website.said = there("Sanditon", format = Import.Said)
        settle()
        assertThat(titles(imports().single().id)).containsExactly("Sanditon")
    }

    @Test
    fun `a server is told only the names that it gave`() = runBlocking<Unit> {
        val free = "free library/${"x".repeat(60)}"
        val _ = phone.said.rate(Other(key = free, title = "Emma", author = "Jane Austen"), 4)
        val _ = phone.said.rate(Other(key = "w2", title = "Persuasion", author = "Jane Austen"), 4)
        settle()
        assertThat(website.said.books.map { it.key }).containsExactly(null, "w2")
    }

    @Test
    fun `one that the server can't take doesn't keep the others from it`() = runBlocking<Unit> {
        bring(book("Emma"))
        settle()
        bring(book("Emma"), book("Persuasion"))
        bring(book("Sanditon"), format = "goodreads")
        website.problems["keep 1"] = SourceProblem.Broken("too large", code = 400)
        assertThat(share()).containsAtLeast("keep 1", "begin").inOrder()
        assertThat(there(2)).containsExactly("Sanditon")
    }

    @Test
    fun `one that goes there in this very moment stops nothing else`() = runBlocking<Unit> {
        bring(book("Emma"))
        settle()
        website.histories[1] = there("Emma", "Sanditon")
        home.value = listOf("Week")
        website.problems["history 1"] = SourceProblem.NotFound()
        assertThat(share(isDone = false)).containsAtLeast("history 1", "home").inOrder()
    }

    @Test
    fun `taken out here while theirs is on its way it is gone on both sides`() = runBlocking<Unit> {
        val import = bring(book("Emma"))
        settle()
        website.histories[1] = there("Emma", "Sanditon")
        website.meanwhile = { if (it == "history 1") phone.histories.remove(import) }
        val _ = share(isDone = false)
        website.meanwhile = {}
        settle()
        assertThat(imports()).isEmpty()
        assertThat(website.histories).isEmpty()
    }

    @Test
    fun `one that the reader is still looking through waits, and is then the same as theirs`() = runBlocking<Unit> {
        val import = phone.histories.bring("kindle", "Kindle.zip", listOf(book("Emma"), book("Persuasion")))
        website.bring(there("Emma", "Sanditon"))
        val _ = share()
        assertThat(imports()).hasSize(1)
        phone.histories.use(import)
        settle()
        assertThat(titles(imports().single().id)).containsExactly("Emma", "Persuasion", "Sanditon")
        assertThat(there(1)).containsExactly("Emma", "Persuasion", "Sanditon")
        assertThat(website.histories).hasSize(1)
    }

    @Test
    fun `one that took the place of a wrong one doesn't bring that back`() = runBlocking<Unit> {
        val wrong = bring(book("Emma"), book("Persuasion"))
        settle()
        phone.histories.remove(wrong)
        bring(book("Sanditon"), book("Lady Susan"))
        settle()
        assertThat(website.removed).containsExactly(1L)
        assertThat(there(2)).containsExactly("Lady Susan", "Sanditon")
        assertThat(titles(imports().single().id)).containsExactly("Lady Susan", "Sanditon")
    }

    @Test
    fun `what the server calls a book isn't news to it`() = runBlocking<Unit> {
        val import = bring(book("Emma"), book("Persuasion"))
        settle()
        val changes = phone.database.shared().histories().first()
        val books = phone.database.pastBooks()
        books.change(books.all(import).map { it.copy(match = Match.Found, key = "w${it.id}") })
        assertThat(share()).isEmpty()
        assertThat(phone.database.shared().histories().first()).isEqualTo(changes)
    }

    @Test
    fun `a phone from an old copy goes on where that was, and undoes nothing`() = runBlocking<Unit> {
        val _ = phone.said.rate(Other(key = "w1", title = "Emma", author = "Jane Austen"), 4)
        val gone = bring(book("Sanditon"), format = "goodreads")
        val import = bring(book("Persuasion").copy(stars = 5.0), book("Lady Susan"))
        settle()
        val (first, second) = website.histories.keys.sorted()
        fromCopy()
        // The histories get other numbers, which were those of others.
        listOf(gone, import).forEach { phone.histories.remove(it) }
        bring(book("Persuasion").copy(stars = 5.0), book("Lady Susan"))
        bring(book("Sanditon"), format = "goodreads")
        website.takeOut(first)
        website.histories[second] = there("Persuasion").run { copy(books = books.map { it.copy(stars = 2.0) }) }
        website.said = website.said.copy(books = emptyList())
        settle()
        assertThat(website.histories.values.single().books.map { it.title to it.stars })
            .containsExactly("Persuasion" to 2.0)
        assertThat(website.said.books).isEmpty()
        val left = imports().single { it.format != Import.Said }
        assertThat(phone.histories.known(left.id).map { it.book.stars }).containsExactly(2.0)
    }

    @Test
    fun `one that a copy brings back beside the same becomes one with it`() = runBlocking<Unit> {
        val import = bring(book("Emma"), book("Persuasion"), book("Lady Susan"))
        settle()
        val older = listOf(book("Emma").copy(stars = 2.0), book("Persuasion"), book("Sanditon")).map { KnownPast(it) }
        website.histories[1] = there("Emma", "Persuasion", "Lady Susan").run {
            copy(books = books.map { it.copy(stars = 5.0) })
        }
        val _ = phone.histories.take(null, "kindle", "", older)
        settle()
        assertThat(imports().map { it.id }).containsExactly(import)
        assertThat(website.histories.keys).containsExactly(1L)
        assertThat(website.histories.getValue(1).books.associate { it.title to it.stars })
            .containsExactly("Emma", 5.0, "Persuasion", 5.0, "Lady Susan", 5.0, "Sanditon", null)
        assertThat(titles(import)).isEqualTo(there(1))
    }

    @Test
    fun `one that was still empty when the app was closed is filled the next time`() = runBlocking<Unit> {
        phone.database.imports().start(Import(format = "kindle", from = "Kindle", at = 1, done = true))
        website.bring(there("Emma"))
        settle()
        assertThat(titles(imports().single().id)).containsExactly("Emma")
    }

    @Test
    fun `one that the server can't take doesn't stop the stars and Home`() = runBlocking<Unit> {
        bring(book("Emma"))
        website.problems["begin"] = SourceProblem.Broken("too large", code = 400)
        assertThat(share()).containsAtLeast("begin", "opinions", "home").inOrder()
    }
}
