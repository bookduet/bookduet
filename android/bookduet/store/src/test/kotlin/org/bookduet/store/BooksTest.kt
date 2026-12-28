package org.bookduet.store

import android.content.Context
import androidx.paging.PagingSource
import androidx.paging.PagingSource.LoadParams
import androidx.paging.PagingSource.LoadResult
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BooksTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val database = Room.inMemoryDatabaseBuilder(context, DuetDatabase::class.java).build()
    private val books = database.books()

    @After
    fun close() = database.close()

    private val epub = listOf(FoundFile("epub"))
    private val fb2 = listOf(FoundFile("fb2"))
    private val war = FoundBook("1", "Война и мир", "Лев Толстой", epub, language = "ru")
    private val about = FoundBook("2", "О книге «Война и мир»", "Борис Эйхенбаум", fb2)
    private val tree = FoundBook("3", "Ёлка", "Михаил Зощенко", fb2, series = "Лёля и Минька", seriesNumber = 1.0)

    @Test
    fun `books are found by title, author and series`() = runTest {
        books.add("calibre", listOf(war, about, tree), now = 1)
        assertThat(titles("толст вой")).containsExactly(war.title)
        assertThat(titles("елка")).containsExactly(tree.title)
        assertThat(titles("Леля")).containsExactly(tree.title)
        assertThat(titles("нет такой")).isEmpty()
        assertThat(titles("  ")).isEmpty()
    }

    @Test
    fun `titles that start with the search come first`() = runTest {
        books.add("calibre", listOf(about, war), now = 1)
        assertThat(titles("война и")).containsExactly(war.title, about.title).inOrder()
    }

    @Test
    fun `adding again adds only what is new`() = runTest {
        books.add("calibre", listOf(war, war), now = 1)
        books.add("calibre", listOf(war, tree), now = 2)
        books.add("phone", listOf(about.copy(files = emptyList())), now = 3)
        assertThat(books.count()).isEqualTo(2)
    }

    @Test
    fun `the same book in two sources is one work with two copies`() = runTest {
        books.add("calibre", listOf(war.copy(about = "Роман")), now = 1)
        books.add(
            "phone",
            listOf(war.copy(key = "a.fb2", title = "Война и мир.", author = "Толстой, Лев", files = fb2, pages = 1300)),
            now = 2
        )
        val work = books.search("война").single()
        assertThat(books.copies(work.id).map { it.source }).containsExactly("calibre", "phone")
        assertThat(work.title).isEqualTo("Война и мир")
        assertThat(work.about).isEqualTo("Роман")
        assertThat(work.pages).isEqualTo(1300)
    }

    @Test
    fun `books without an author are never taken for the same`() = runTest {
        books.add("phone", listOf(war.copy(key = "a", author = ""), war.copy(key = "b", author = "")), now = 1)
        assertThat(books.count()).isEqualTo(2)
    }

    @Test
    fun `what a source corrected is corrected here, and found by its new name`() = runTest {
        books.add("calibre", listOf(war.copy(title = "Voina i mir")), now = 1)
        books.add("calibre", listOf(war), now = 2)
        assertThat(titles("война")).containsExactly(war.title)
        assertThat(titles("voina")).isEmpty()
        assertThat(books.count()).isEqualTo(1)
    }

    @Test
    fun `a book the source no longer has goes, unless it was downloaded`() = runTest {
        books.add("calibre", listOf(war, tree, about), now = 1)
        val kept = books.copies(books.search("елка").single().id).single()
        books.setSaved(kept.id, "/files/tree.fb2")
        books.add("calibre", listOf(war), now = 2)
        books.dropUnseen("calibre", since = 2, keepSaved = true)
        assertThat(titles("война")).containsExactly(war.title)
        assertThat(titles("елка")).containsExactly(tree.title)
        books.dropUnseen("calibre", since = 2, keepSaved = false)
        assertThat(titles("елка")).isEmpty()
    }

    @Test
    fun `a book that comes back has its notes and its place again`() = runTest {
        books.add("calibre", listOf(war), now = 1)
        val work = books.search("война").single().id
        database.readings().put(Reading(work, 0.3, openedAt = 1))
        books.removeSource("calibre", keepSaved = false)
        books.add("phone", listOf(war), now = 2)
        assertThat(books.search("война").single().id).isEqualTo(work)
        assertThat(books.count()).isEqualTo(1)
    }

    @Test
    fun `a source that is removed leaves what was downloaded from it`() = runTest {
        books.add("calibre", listOf(war, tree), now = 1)
        books.setSaved(books.copies(books.search("елка").single().id).single().id, "/files/tree.fb2")
        books.removeSource("calibre", keepSaved = true)
        assertThat(titles("елка")).containsExactly(tree.title)
        assertThat(titles("война")).isEmpty()
    }

    @Test
    fun `the formats of one book are copies of one work, also when one comes later`() = runTest {
        books.add("calibre", listOf(war.copy(files = epub + fb2)), now = 1)
        books.add("calibre", listOf(war.copy(files = epub + FoundFile("m4b"))), now = 2)
        val work = books.search("война").single()
        assertThat(books.copies(work.id).map { it.format }).containsExactly("epub", "fb2", "m4b")
        assertThat(work.addedAt).isEqualTo(1)
    }

    @Test
    fun `a book is found however its apostrophe is written`() = runTest {
        books.add("calibre", listOf(tree.copy(title = "Об\u02BCєкт"), war.copy(author = "O'Brien")), now = 1)
        assertThat(titles("об'єкт")).hasSize(1)
        assertThat(titles("obrien")).hasSize(1)
    }

    @Test
    fun `removing a source leaves the books of the others`() = runTest {
        books.add("calibre", listOf(war, tree), now = 1)
        books.add("phone", listOf(about), now = 1)
        books.removeSource("calibre", keepSaved = false)
        assertThat(titles("война")).containsExactly(about.title)
        assertThat(books.count()).isEqualTo(1)
    }

    @Test
    fun `removing a source keeps what the reader did with its books`() = runTest {
        books.add("calibre", listOf(war, tree), now = 1)
        val work = books.search("война").single().id
        val note = Mark("a", work, MarkKind.Highlight, at = "epubcfi(/6/2)", fraction = 0.1, note = "!", madeAt = 5)
        database.marks().put(note)
        books.removeSource("calibre", keepSaved = false)
        assertThat(database.marks().of(work).first()).containsExactly(note)
        assertThat(books.work(work).first()?.gone).isTrue()
        assertThat(books.count()).isEqualTo(0)
        assertThat(titles("война")).isEmpty()
        assertThat(first(books.shelf(ShelfQuery.of(ShelfQuery.Order.Title)))).isEmpty()
    }

    @Test
    fun `a book seen elsewhere keeps its number when seen again`() = runTest {
        val others = database.others()
        val first = others.remember(Other(key = "gutenberg:11", title = "Alice", author = "Lewis Carroll"))
        others.remember(Other(key = "gutenberg:12", title = "Looking-Glass", author = "Lewis Carroll"))
        val again = others.remember(
            Other(key = "gutenberg:11", title = "Alice in Wonderland", author = "Lewis Carroll")
        )
        assertThat(again).isEqualTo(first)
        assertThat(others.of(first).first()?.title).isEqualTo("Alice in Wonderland")
    }

    @Test
    fun `lists are sorted without regard to letter marks`() = runTest {
        books.add("calibre", listOf(tree, war), now = 1)
        books.add("calibre", listOf(about), now = 2)
        assertThat(
            first(books.shelf(ShelfQuery.of(ShelfQuery.Order.Title)))
        ).containsExactly(war.title, tree.title, about.title).inOrder()
        assertThat(
            first(books.shelf(ShelfQuery.of(ShelfQuery.Order.Author)))
        ).containsExactly(about.title, war.title, tree.title).inOrder()
        assertThat(first(books.shelf(ShelfQuery.of(ShelfQuery.Order.Added))).first()).isEqualTo(about.title)
    }

    @Test
    fun `a search has first what is called just that, then what begins with it`() = runTest {
        fun of(title: String) = FoundBook(title, title, "Hugh Howey", listOf(FoundFile("epub")))
        val all = listOf("Died in the Wool", "Wool Omnibus", "Wool (Wool Trilogy Series)", "Dust (Wool Trilogy Series)")
        books.add("s", all.map(::of), now = 1)
        assertThat(first(books.shelf(ShelfQuery.of(ShelfQuery.Order.Closest, "wool"))))
            .containsExactly(all[2], all[1], all[0], all[3]).inOrder()
    }

    private suspend fun titles(text: String) = books.search(text).map { it.title }

    private suspend fun first(list: PagingSource<Int, WorkOnShelf>): List<String> {
        val page = list.load(LoadParams.Refresh(null, 10, false)) as LoadResult.Page
        return page.data.map { it.work.title }
    }

    @Test
    fun `the best of a genre, in the languages asked for, by as many readers as asked for`() = runTest {
        fun of(title: String, language: String?, vararg genres: String) =
            FoundBook(title, title, "A", listOf(FoundFile("epub")), language = language, genres = genres.toList())
        books.add(
            "s",
            listOf(
                of("Few", "en", "Fantasy"),
                of("Many", null, "Air", "fantasy"),
                of("Dark", "en", "Dark fantasy"),
                of("Other", "de", "Fantasy"),
                of("Unread", "en", "Fantasy")
            ),
            1
        )
        mapOf("Few" to 10, "Many" to 90_000, "Dark" to 90, "Other" to 90, "Unread" to 9)
            .forEach { (title, ratings) -> books.setScore(books.search(title).first().id, 4.6, ratings) }
        val question = ShelfQuery.of(
            ShelfQuery.Order.Score,
            genres = setOf("Fantasy"),
            languages = setOf("en"),
            ratings = 10..Int.MAX_VALUE
        )
        val page = books.shelf(question).load(androidx.paging.PagingSource.LoadParams.Refresh(null, 9, false))
        val found = (page as androidx.paging.PagingSource.LoadResult.Page).data.map { it.work.title }
        assertThat(found).containsExactly("Many", "Few").inOrder()
    }

    @Test
    fun `a score is kept with when everybody had answered, and asked for again under a new name`() = runTest {
        books.add("s", listOf(war, tree), now = 1)
        val (first, second) = listOf("война", "елка").map { books.search(it).single().id }
        books.setScores(listOf(Scored(first, 4.5, 90, at = 5), Scored(second, null, 0, at = 5)))
        assertThat(books.work(first).first()!!.run { Triple(score, ratings, scoredAt) }).isEqualTo(Triple(4.5, 90, 5L))
        assertThat(books.work(second).first()!!.scoredAt).isEqualTo(5)
        books.setScore(first, 4.6, 95)
        assertThat(books.work(first).first()!!.scoredAt).isEqualTo(5)
        books.add("s", listOf(war.copy(year = 1869), tree.copy(title = "Ёлка и другие")), now = 2)
        assertThat(books.work(first).first()!!.scoredAt).isEqualTo(5)
        assertThat(books.work(second).first()!!.scoredAt).isNull()
    }

    @Test
    fun `only books with a high enough score are shown, and with 0 those that have one`() = runTest {
        books.add("s", listOf(war, about, tree), now = 1)
        books.setScore(books.search("елка").single().id, 3.9, 9)
        books.setScore(books.search("эйхенбаум").single().id, 4.0, 9)
        suspend fun count(rated: Double?) =
            books.shelfCount(ShelfQuery.of(ShelfQuery.Order.Score, rated = rated)).first()
        assertThat(listOf(null, 0.0, 4.0, 4.3).map { count(it) }).containsExactly(3, 2, 1, 0).inOrder()
        // Under their covers it says 4.3 and 4.2.
        books.setScore(books.search("елка").single().id, 4.25, 9)
        books.setScore(books.search("эйхенбаум").single().id, 4.24, 9)
        assertThat(count(4.3)).isEqualTo(1)
    }

    @Test
    fun `authors go from A to Z, and then come numbers and those that nobody knows`() = runTest {
        fun by(author: String, title: String = "By $author") = FoundBook(title, title, author, listOf(FoundFile("pdf")))
        val unknown = listOf("1314.pdf", "Mathcad 13.pdf", "...", "7", "Unknown", "Неизвестен", "")
        val known = listOf("Ann", "Борис", "50 Cent", "Zoe")
        books.add("calibre", (unknown + known).map { by(it) } + by("Zoe", "Another"), now = 1)
        val some = PagingSource.LoadParams.Refresh<Int>(null, 20, false)
        val all = books.authors("").load(some) as PagingSource.LoadResult.Page
        assertThat(all.data).containsExactly(
            AuthorRow("Ann", 1), AuthorRow("Zoe", 2), AuthorRow("Борис", 1), AuthorRow("50 Cent", 1), AuthorRow("", 7)
        ).inOrder()
        assertThat(books.authorsRead("", 9).first()).isEmpty()
        val read = books.search("Another").single().id
        database.readings().put(Reading(read, finishedAt = 1))
        assertThat(books.authorsRead("", 9).first()).containsExactly(AuthorRow("Zoe", 2, read = 1))
        assertThat(books.authorsRead("ann", 9).first()).isEmpty()
        // The source names the file every time, which is no news.
        books.add("calibre", listOf(by("1314.pdf")), now = 2)
        assertThat(books.search("1314").single().author).isEmpty()
    }

    @Test
    fun `the names of all books come in parts`() = runTest {
        books.add("s", listOf(war, about, tree), now = 1)
        val first = books.names(after = 0, limit = 2)
        val rest = books.names(after = first.last().id, limit = 2)
        assertThat((first + rest).map { it.title }).containsExactly(war.title, about.title, tree.title)
    }
}
