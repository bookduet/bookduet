package org.bookduet.suggestions

import com.google.common.truth.Truth.assertThat
import java.time.Duration
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.bookduet.server.KnownBook
import org.bookduet.server.Suggestions
import org.bookduet.server.Suggestions.Kind
import org.bookduet.store.Taste
import org.bookduet.store.TasteKind
import org.bookduet.testing.suggesting.TestPhone
import org.bookduet.testing.suggesting.avalon
import org.bookduet.testing.suggesting.courts
import org.bookduet.testing.suggesting.found
import org.bookduet.testing.suggesting.known
import org.bookduet.testing.suggesting.other
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DiscoveriesTest {

    private val phone = TestPhone()
    private val loved = says(Kind.LovedInGenres, null, listOf(courts, avalon))

    @After
    fun close() = phone.database.close()

    private fun says(kind: Kind, about: String?, books: List<KnownBook>) =
        Suggestions.Row(kind.name, kind, about, books)

    private fun TestScope.start() = phone.discoveries(backgroundScope)

    private suspend fun StateFlow<Board>.answered(fits: (Board) -> Boolean = { true }) = first { !it.busy && fits(it) }

    private fun Board.titles(row: String) = row(row)?.books?.map { it.book.title }

    @Test
    fun `the phone suggests by itself where there is no server`() = runTest {
        phone.server.there.value = false
        phone.own("Read", "One", "Two", "Three")
        phone.finish("Read")
        val board = start().mine.answered { it.rows.isNotEmpty() }
        assertThat(board.titles("BecauseOf Read")).containsExactly("One", "Two", "Three")
        assertThat(board.row("BecauseOf Read")!!.reading).isFalse()
        assertThat(board.titles("Pick")).isNotEmpty()
        assertThat(board.there).isFalse()
        assertThat(board.failed).isFalse()
    }

    @Test
    fun `what the server says of the reader's own books stands instead of the phone's, and only of those`() = runTest {
        phone.own("Read", "One", "Two", "Three")
        phone.finish("Read")
        val two = known("Two", "Two's author")
        phone.server.rows = listOf(says(Kind.BecauseOf, "Read", listOf(courts, two)))
        val board = start().mine.answered { it.rows.isNotEmpty() }
        assertThat(board.rows.map { it.kind }).containsExactly(Kind.Pick, Kind.LovedInGenres, Kind.BecauseOf).inOrder()
        assertThat(board.titles("BecauseOf Read")).containsExactly("Two")
    }

    @Test
    fun `a row of the reader's own books has the name of the one of all books, and other books`() = runTest {
        phone.own("One")
        phone.server.rows = listOf(says(Kind.LovedInGenres, null, listOf(courts, known("One", "One's author"))))
        val found = start()
        suspend fun titles(yours: Boolean) =
            found.row(Kind.LovedInGenres.name, yours).first { it != null }!!.books.map { it.book.title }
        assertThat(titles(yours = true)).containsExactly("One")
        assertThat(titles(yours = false)).containsExactly(courts.title, "One")
    }

    @Test
    fun `a hidden row is gone at once, until it is shown again`() = runTest {
        phone.server.rows = listOf(loved)
        val found = start()
        found.all.answered { it.row(loved.kind.name) != null }
        found.hide(loved.kind.name)
        found.all.answered { it.rows.isEmpty() }
        found.show(loved.kind.name)
        found.all.answered { it.row(loved.kind.name) != null }
    }

    @Test
    fun `a refused or read book leaves every row, but one that was read can be news to the ears`() = runTest {
        phone.server.rows = listOf(loved, says(Kind.NowAsAudio, null, listOf(courts, avalon)))
        val found = start()
        found.all.answered { it.rows.size == 2 }
        phone.said.refuse(other(courts))
        found.all.answered { board -> board.rows.all { row -> row.books.map { it.book } == listOf(avalon) } }
        phone.said.read(other(avalon))
        val board = found.all.answered { it.rows.size == 1 }
        assertThat(board.titles("NowAsAudio")).containsExactly(avalon.title)
    }

    @Test
    fun `while the server is silent, there is its last answer with the time of it`() = runTest {
        phone.server.rows = listOf(loved)
        val at = phone.clock.millis()
        start().all.answered { it.rows.isNotEmpty() }
        phone.server.silent = true
        phone.clock.pass(Duration.ofDays(3))
        val board = start().all.answered()
        assertThat(board.titles(loved.kind.name)).hasSize(2)
        assertThat(board.failed to board.since).isEqualTo(true to at)
    }

    @Test
    fun `the server is asked again after half a day, or when the reader's taste is another`() = runTest {
        phone.server.rows = listOf(loved)
        suspend fun asked(): Int {
            start().all.answered { it.rows.isNotEmpty() }
            return phone.server.suggestionsAsked
        }
        assertThat(listOf(asked(), asked())).isEqualTo(listOf(1, 1))
        phone.clock.pass(Duration.ofHours(13))
        assertThat(asked()).isEqualTo(2)
        phone.database.tastes().put(Taste(kind = TasteKind.Genre, name = "Fantasy", liked = true))
        assertThat(asked()).isEqualTo(3)
    }

    @Test
    fun `two books, and two rows, that go by the same name are there once`() = runTest {
        val poems = listOf(known("Poems", "").copy(key = "1"), known("Poems", "").copy(key = "2"))
        phone.server.rows = listOf(says(Kind.Genre, "Poetry", poems), says(Kind.Genre, "Poetry", listOf(courts)))
        val board = start().all.answered { it.rows.isNotEmpty() }
        assertThat(board.rows.map { it.id }).containsExactly("Genre Poetry")
        assertThat(board.titles("Genre Poetry")).containsExactly("Poems")
    }

    @Test
    fun `two books of the reader's own with one name are both there, each with a key of its own`() = runTest {
        phone.server.there.value = false
        val books = listOf("1", "2").map { found("Poems", "").copy(key = it, pages = 90) }
        phone.database.books().add("s", books, 1)
        val row = start().mine.answered { it.row("Short") != null }.row("Short")!!
        assertThat(row.books.map { it.key }.toSet()).hasSize(2)
    }

    @Test
    fun `without a server the phone names the loved books itself, for children only when they read those`() = runTest {
        phone.server.there.value = false
        phone.own("One", "Two", "Three", "Four", "Read", genre = "det_classic")
        phone.own("Alice", genre = "child_tale")
        val kind = Kind.LovedInGenres.name
        val all = start().mine.answered { it.row(kind) != null }.row(kind)!!
        assertThat(all.about).isNull()
        assertThat(all.books.map { it.book.title }).containsExactly("One", "Two", "Three", "Four", "Read")
        phone.finish("Read")
        val theirs = start().mine.answered { it.row(kind)?.about != null }.row(kind)!!
        assertThat(theirs.about).isEqualTo("Crime, Classics")
        assertThat(theirs.books.map { it.book.title }).containsExactly("One", "Two", "Three", "Four")
        phone.database.tastes().put(Taste(kind = TasteKind.Genre, name = "Fairy tales", liked = true))
        val mine = start().mine.answered { board -> board.row(kind)!!.books.any { it.book.title == "Alice" } }
        assertThat(mine.row(kind)!!.books).hasSize(5)
    }

    @Test
    fun `the phone names no genre and no author that the reader never wants to see`() = runTest {
        phone.server.there.value = false
        phone.own("One", "Two", "Three", "Four", genre = "Horror")
        phone.own("Mild", "Calm", genre = "Classics")
        phone.database.tastes().put(Taste(kind = TasteKind.Genre, name = "Horror", liked = false))
        phone.database.tastes().put(Taste(kind = TasteKind.Author, name = "Calm's author", liked = false))
        val board = start().mine.answered { it.rows.isNotEmpty() }
        assertThat(board.titles(Kind.LovedInGenres.name)).containsExactly("Mild")
        assertThat(board.titles(Kind.Pick.name)).containsNoneOf("One", "Two", "Three", "Four", "Calm")
    }

    @Test
    fun `a book that its source no longer has leaves what the phone suggests`() = runTest {
        phone.server.there.value = false
        phone.own("Read", "One", "Two", "Three", "Four")
        phone.finish("Read")
        val mine = start().mine
        backgroundScope.launch { mine.collect {} }
        val rows = listOf("BecauseOf Read", Kind.Pick.name)
        mine.answered { board -> rows.all { board.titles(it)?.contains("One") == true } }
        phone.database.books().dropUntouched("s", listOf("One"))
        mine.answered { board -> rows.all { board.titles(it)?.contains("One") == false } }
    }

    @Test
    fun `a book of their own that they finish leaves the rows at once`() = runTest {
        phone.own("Read", "One", "Two")
        phone.finish("Read")
        phone.server.rows = listOf(
            says(Kind.BecauseOf, "Read", listOf("One", "Two").map { known(it, "$it's author") })
        )
        val mine = start().mine
        // The reader stays there.
        backgroundScope.launch { mine.collect {} }
        mine.answered { it.titles("BecauseOf Read")?.size == 2 }
        phone.finish("One")
        assertThat(mine.answered { it.titles("BecauseOf Read") != listOf("One", "Two") }.titles("BecauseOf Read"))
            .containsExactly("Two")
    }
}
