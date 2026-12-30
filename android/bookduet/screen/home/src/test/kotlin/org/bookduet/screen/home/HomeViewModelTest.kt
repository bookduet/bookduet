package org.bookduet.screen.home

import com.google.common.truth.Truth.assertThat
import java.lang.reflect.Proxy
import java.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.bookduet.library.Aloud
import org.bookduet.library.Goals
import org.bookduet.library.Hearing
import org.bookduet.library.Listable
import org.bookduet.library.NextReads
import org.bookduet.library.OwnLists
import org.bookduet.library.OwnRows
import org.bookduet.library.Progress
import org.bookduet.library.ReadingTime
import org.bookduet.library.WhySilent
import org.bookduet.library.sync.SyncParts
import org.bookduet.library.sync.Syncing
import org.bookduet.nav.To
import org.bookduet.ratings.KeptScores
import org.bookduet.server.BookList
import org.bookduet.server.KnownBook
import org.bookduet.server.Suggestions
import org.bookduet.server.Suggestions.Kind
import org.bookduet.sources.ServerClocks
import org.bookduet.sources.Sources
import org.bookduet.store.Connected
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.store.Mark
import org.bookduet.store.MarkKind
import org.bookduet.store.Other
import org.bookduet.store.PlaceKind
import org.bookduet.store.Reading
import org.bookduet.store.Sitting
import org.bookduet.store.Taste
import org.bookduet.store.TasteKind
import org.bookduet.store.Tastes
import org.bookduet.testing.suggesting.TestPhone
import org.bookduet.testing.suggesting.avalon
import org.bookduet.testing.suggesting.courts
import org.bookduet.testing.suggesting.found
import org.bookduet.testing.suggesting.known
import org.bookduet.testing.suggesting.other
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HomeViewModelTest {
    private val phone = TestPhone()
    private val database = phone.database
    private val scope = CoroutineScope(SupervisorJob())
    private val online = MutableStateFlow(true)
    private val lists = OwnLists(database.lists(), phone.clock)
    private var next = phone.next
    private var hears: (Long) -> Flow<Hearing> = { emptyFlow() }
    private val connected = MutableStateFlow(emptyList<Connected>())

    // The test itself keeps the main thread busy.
    @Before
    fun elsewhere() = Dispatchers.setMain(Dispatchers.Default)

    @After
    fun close() {
        scope.cancel()
        database.close()
        Dispatchers.resetMain()
    }

    /** A server and sources that say nothing. */
    private inline fun <reified T : Any> silent(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, _, _ -> emptyFlow<Any>() } as T

    private fun syncing() = Syncing(
        SyncParts(
            silent(),
            silent(),
            ServerClocks(),
            silent(),
            database.books(),
            database.nexts(),
            database.answers(),
            database.exchanges()
        ),
        Progress(database.books(), database.readings(), database.places(), database.sittings(), phone.clock),
        phone.settings,
        {},
        emptySet(),
        phone.clock,
        scope
    )

    private fun own() = OwnPieces(
        phone.shelf,
        OwnRows(database.nexts(), phone.shelf, database.pastBooks(), database.lists(), lists),
        next,
        object : Aloud {
            override fun silence(work: Long) = emptyFlow<WhySilent?>()
            override fun of(work: Long, open: Long?) = hears(work)
        },
        ReadingTime(database.stats(), phone.settings, phone.clock),
        phone.settings,
        database.marks()
    )

    private fun parts() = HomeParts(
        own(),
        SuggestedPieces(phone.discoveries(scope), phone.bestsellers, phone.free, phone.hand, phone.says, phone.ways),
        phone.shelf,
        phone.settings,
        object : Sources by phone.library {
            override val connected = this@HomeViewModelTest.connected
        },
        syncing(),
        KeptScores(phone.ratings, database.books(), phone.clock, scope),
        phone.hand
    )

    private fun home() = HomeViewModel(parts(), online)

    private suspend fun shows(home: HomeViewModel = home(), fits: (HomeState) -> Boolean) =
        withTimeout(10.seconds) { home.state.first { it != null && fits(it) }!! }

    private suspend fun only(vararg parts: HomePart) = phone.settings.set(HomePart.Chosen, parts.toList())

    private inline fun <reified T : Piece> HomeState.piece() = pieces.filterIsInstance<T>().firstOrNull()

    /** The one row of a Home that has only [part]. */
    private suspend fun row(part: HomePart, fits: (Piece.Row) -> Boolean = { true }): Piece.Row {
        only(part)
        return shows { it.piece<Piece.Row>()?.let(fits) == true }.piece<Piece.Row>()!!
    }

    private fun Piece.Row.titles() = books.map { it.book.title }

    private suspend fun add(vararg titles: String, at: Long = 1) =
        database.books().add("s", titles.map { found(it, "Jane Austen") }, at)

    private suspend fun open(title: String, at: Long, fraction: Double = 0.3) {
        database.readings().put(Reading(phone.id(title), fraction = fraction, openedAt = at))
        database.books().setOpened(phone.id(title), at)
    }

    @Test
    fun `the book to go on with is there before anything else is worked out`() = runBlocking {
        add("Emma")
        open("Emma", 1)
        next = NextReads(
            database.nexts(),
            object : Tastes by database.tastes() {
                override fun all() = flow<List<Taste>> { awaitCancellation() }
            }
        )
        phone.server.silent = true
        val state = shows { true }
        assertThat(state.piece<Piece.GoOn>()?.book?.work?.title).isEqualTo("Emma")
    }

    @Test
    fun `the book to go on with says why it can't be heard, once that is known`() = runBlocking {
        database.books().add("s", listOf(FoundBook("1", "Emma", "Jane Austen", listOf(FoundFile("cbz")))), now = 1)
        open("Emma", 1)
        val emma = phone.id("Emma")
        val known = CompletableDeferred<Hearing>()
        hears = { work -> flow { if (work == emma) emit(known.await()) } }
        val home = home()
        assertThat(shows(home) { true }.piece<Piece.GoOn>()?.hearing).isNull()
        val why = Hearing.No(WhySilent.Pictures)
        known.complete(why)
        assertThat(shows(home) { it.piece<Piece.GoOn>()?.hearing != null }.piece<Piece.GoOn>()?.hearing).isEqualTo(why)
    }

    @Test
    fun `beside the last book are the others that are open`() = runBlocking {
        add("Emma", "Persuasion", "Lady Susan", "Sanditon")
        listOf("Emma", "Persuasion", "Lady Susan").forEachIndexed { at, title -> open(title, at + 1L) }
        val piece = shows { it.piece<Piece.GoOn>()?.others.orEmpty().isNotEmpty() }.piece<Piece.GoOn>()!!
        assertThat(piece.book.work.title).isEqualTo("Lady Susan")
        assertThat(piece.others.map { it.work.title }).containsExactly("Persuasion", "Emma").inOrder()
    }

    private suspend fun sits(daysAgo: Long, minutes: Long) {
        val from = phone.clock.millis() - Duration.ofDays(daysAgo).toMillis()
        val millis = Duration.ofMinutes(minutes).toMillis()
        database.sittings().put(
            Sitting("$daysAgo", phone.id("Emma"), PlaceKind.Text, from, from + millis, millis, utcOffset = 0)
        )
    }

    @Test
    fun `the week says how long the reader read, on which days, and how far the year's goal is`() = runBlocking<Unit> {
        add("Emma", "Persuasion")
        only(HomePart.Week)
        phone.settings.set(Goals.Yearly, 12)
        sits(daysAgo = 0, minutes = 30)
        sits(daysAgo = 2, minutes = 40)
        sits(daysAgo = 9, minutes = 50)
        phone.finish("Persuasion")
        val week = shows { it.piece<Piece.Week>()?.finished == 1 }.piece<Piece.Week>()!!
        assertThat(week.millis).isEqualTo(Duration.ofMinutes(70).toMillis())
        assertThat(week.days).containsExactly(false, false, false, false, true, false, true).inOrder()
        assertThat(week.goal to week.year).isEqualTo(12 to 2026)
    }

    @Test
    fun `a part that has nothing to say isn't there`() = runBlocking<Unit> {
        add("Emma")
        val state = shows { it.pieces.any { piece -> piece is Piece.Pick } }
        assertThat(state.piece<Piece.Week>()).isNull()
        assertThat(state.piece<Piece.GoOn>()).isNull()
        assertThat(state.noBooks).isFalse()
    }

    @Test
    fun `without any book there is no Home yet`() = runBlocking<Unit> { shows { it.noBooks } }

    @Test
    fun `the parts are those the reader chose, in their order`() = runBlocking<Unit> {
        phone.own("Read", "One", "Two", "Three")
        phone.finish("Read")
        open("One", 1)
        only(HomePart.BecauseOf, HomePart.Continue)
        val state = shows { it.pieces.size == 2 }
        assertThat(state.pieces.map { it.key }).containsExactly("BecauseOf BecauseOf Read", "go on").inOrder()
    }

    @Test
    fun `a row of what the reader read leads to more like it`() = runBlocking<Unit> {
        phone.own("Read", "One", "Two", "Three")
        phone.finish("Read")
        val row = row(HomePart.BecauseOf)
        assertThat(row.titles()).containsExactly("One", "Two", "Three")
        assertThat(row.all).isEqualTo(To.BestOf(row = "BecauseOf Read", yours = true))
    }

    @Test
    fun `bestsellers are what many love first, then the unrated, without those the reader read`() = runBlocking<Unit> {
        add("Emma")
        val new = known("Watch the Quiet Snow", "Mick Herron")
        val few = known("The Boy from the Woods", "Harlan Coben", 3.9, 13)
        phone.server.shops = listOf(BookList("apple", "Apple Books", listOf(few, new, courts, avalon)))
        phone.said.read(other(courts))
        val row = row(HomePart.Bestsellers) { it.books.size == 3 }
        assertThat(row.titles()).containsExactly(avalon.title, few.title, new.title).inOrder()
        assertThat(row.all).isEqualTo(To.Bestsellers)
    }

    @Test
    fun `an own book that a shop calls something else leaves the bestsellers once it is read`() = runBlocking<Unit> {
        phone.own("Philosopher's Stone")
        val stone = known("Sorcerer's Stone", "J. K. Rowling", 4.5, 9_000) {
            copy(names = listOf(KnownBook.Name("Philosopher's Stone", "Philosopher's Stone's author")))
        }
        phone.server.shops = listOf(BookList("apple", "Apple Books", listOf(stone, courts)))
        val home = home()
        fun HomeState.sells() = pieces.filterIsInstance<Piece.Row>().find { it.part == HomePart.Bestsellers }?.titles()
        val before = shows(home) { it.sells()?.size == 2 }
        assertThat(before.sells()).contains(stone.title)
        phone.finish("Philosopher's Stone")
        assertThat(shows(home) { it.sells()?.size == 1 }.sells()).containsExactly(courts.title)
    }

    @Test
    fun `a bestseller that was read or refused under its other name isn't there`() = runBlocking<Unit> {
        add("Emma")
        fun called(title: String, other: String) =
            known(title, "An author", 4.5, 9_000) { copy(names = listOf(KnownBook.Name(other, "An author"))) }
        val books = listOf(
            called("Sorcerer's Stone", "Philosopher's Stone"),
            called("Northern Lights", "The Golden Compass")
        )
        phone.server.shops = listOf(BookList("apple", "Apple Books", books + courts))
        phone.said.read(Other(key = "a", title = "Philosopher's Stone", author = "An author"))
        phone.said.refuse(Other(key = "b", title = "The Golden Compass", author = "An author"))
        assertThat(row(HomePart.Bestsellers) { it.books.size == 1 }.titles()).containsExactly(courts.title)
    }

    @Test
    fun `bestsellers for children are for who reads such books`() = runBlocking<Unit> {
        add("Emma")
        val picture = known("The Gruffalo", "Julia Donaldson", 4.7, 50_000) { copy(children = true) }
        phone.server.shops = listOf(BookList("apple", "Apple Books", listOf(picture, courts)))
        assertThat(row(HomePart.Bestsellers).titles()).containsExactly(courts.title)
        database.tastes().put(Taste(kind = TasteKind.Genre, name = "Children's books", liked = true))
        assertThat(row(HomePart.Bestsellers) { it.books.size == 2 }.titles()).contains(picture.title)
    }

    @Test
    fun `until the shops have answered nothing is said of bestsellers, not that there are none`() = runBlocking<Unit> {
        phone.server.shops = listOf(BookList("apple", "Apple Books", listOf(courts)))
        assertThat(parts().of(HomePart.Bestsellers, online = true).first()).hasSize(1)
    }

    @Test
    fun `a wanted book that two places know is there once`() = runBlocking<Unit> {
        add("Emma")
        val wool = Other(key = "w1", title = "Wool", author = "Hugh Howey")
        val both = listOf(wool, wool.copy(key = "free1")).map { database.others().remember(it) }
        lists.add(lists.wanted(), Listable(others = both))
        assertThat(row(HomePart.Wanted).titles()).containsExactly("Wool")
    }

    @Test
    fun `who comes back to Home finds it as it was, while it is worked out anew`() = runBlocking<Unit> {
        phone.own("Read", "One", "Two", "Three")
        phone.finish("Read")
        val home = home()
        suspend fun keys(fits: (List<String>) -> Boolean) =
            withTimeout(10.seconds) { home.now.map { it.pieces.map(Piece::key) }.first(fits) }
        val _ = keys { "BecauseOf BecauseOf Read" in it }
        assertThat(keys { true }).contains("BecauseOf BecauseOf Read")
    }

    @Test
    fun `books that came after the rest, those one wants, and those by known authors have rows`() = runBlocking<Unit> {
        database.connections().put(Connected("s", "calibre", "s", addedAt = 1))
        val later = Duration.ofDays(3).toMillis()
        add("Emma", "Persuasion", *Array(20) { "Letters $it" })
        add("Sanditon", at = later)
        assertThat(row(HomePart.Added).titles()).containsExactly("Sanditon")
        phone.finish("Emma")
        assertThat(row(HomePart.Authors).titles()).hasSize(3)
        lists.add(lists.wanted(), Listable(works = listOf(phone.id("Persuasion"))))
        val wanted = row(HomePart.Wanted)
        assertThat(wanted.titles()).containsExactly("Persuasion")
        assertThat(wanted.all).isEqualTo(To.Library(list = lists.wanted()))
    }

    @Test
    fun `short books and free ones have rows too, and what became an audiobook`() = runBlocking<Unit> {
        phone.own("One")
        phone.library.books = listOf(found("White Fang", "Jack London"))
        phone.server.rows = listOf(Suggestions.Row("audio", Kind.NowAsAudio, null, listOf(courts, avalon)))
        assertThat(row(HomePart.Audio).titles()).containsExactly(courts.title, avalon.title)
        assertThat(row(HomePart.Free).titles()).containsExactly("White Fang")
        database.books().add("s", listOf(found("Poems", "Ann").copy(pages = 90)), 1)
        assertThat(row(HomePart.Short).titles()).containsExactly("Poems")
    }

    @Test
    fun `each day there is another passage that the reader marked`() = runBlocking<Unit> {
        add("Emma")
        only(HomePart.Passage)
        fun mark(id: String, kind: MarkKind, text: String?) =
            Mark(id, runBlocking { phone.id("Emma") }, kind, at = "here", fraction = 0.1, text = text, madeAt = 1)
        database.marks().put(mark("a", MarkKind.Highlight, "First"))
        database.marks().put(mark("b", MarkKind.Highlight, "Second"))
        database.marks().put(mark("c", MarkKind.Bookmark, "No quote"))
        suspend fun text() = shows { it.piece<Piece.Passage>() != null }.piece<Piece.Passage>()!!.mark.text
        val today = text()
        phone.clock.pass(Duration.ofDays(1))
        assertThat(listOf(today, text())).containsExactly("First", "Second")
        assertThat(shows { it.pieces.isNotEmpty() }.piece<Piece.Passage>()!!.title).isEqualTo("Emma")
    }

    @Test
    fun `without a connection there is what is on the phone, and the place waits for the server`() = runBlocking<Unit> {
        add("Emma", "Persuasion")
        val copy = database.books().copies(phone.id("Emma")).single()
        database.books().setSaved(copy.id, "/emma.epub")
        open("Persuasion", 1)
        online.value = false
        connected.value = listOf(Connected("s", "calibre", "s", address = "https://home", addedAt = 1))
        val state = shows { it.piece<Piece.Row>() != null }
        assertThat(state.pieces.map { it.key }).containsExactly("Saved ")
        assertThat(state.piece<Piece.Row>()!!.titles()).containsExactly("Emma")
        assertThat(state.syncs).isTrue()
    }
}
