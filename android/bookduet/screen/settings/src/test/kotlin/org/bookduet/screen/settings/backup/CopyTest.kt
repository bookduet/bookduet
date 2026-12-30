package org.bookduet.screen.settings.backup

import com.google.common.truth.Truth.assertThat
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.bookduet.screen.settings.MovedClock
import org.bookduet.screen.settings.OnlyKinds
import org.bookduet.screen.settings.newDatabase
import org.bookduet.store.BookList
import org.bookduet.store.Connected
import org.bookduet.store.DuetDatabase
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.store.Hidden
import org.bookduet.store.Import
import org.bookduet.store.Listed
import org.bookduet.store.Mark
import org.bookduet.store.MarkKind
import org.bookduet.store.Match
import org.bookduet.store.Named
import org.bookduet.store.Other
import org.bookduet.store.Past
import org.bookduet.store.PastNote
import org.bookduet.store.PastSitting
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.bookduet.store.Reading
import org.bookduet.store.Setting
import org.bookduet.store.Shared
import org.bookduet.store.Sitting
import org.bookduet.store.Taste
import org.bookduet.store.TasteKind
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A copy made on one phone and brought back on another, or on the same one. */
@RunWith(RobolectricTestRunner::class)
class CopyTest {

    private val old = newDatabase()
    private val new = newDatabase()
    private val clock = MovedClock()

    @After
    fun close() {
        old.close()
        new.close()
    }

    private val epub = listOf(FoundFile("epub"))
    private val amber = FoundBook("1", "Nine Princes in Amber", "Roger Zelazny", epub, isbn = "0380014300", year = 1970)
    private val emma = FoundBook("2", "Emma", "Jane Austen", epub)

    private suspend fun copyOf(database: DuetDatabase): ByteArray =
        ByteArrayOutputStream().also { CopyWriter(database, clock).write(it) }.toByteArray()

    private suspend fun bringTo(database: DuetDatabase, copy: ByteArray) =
        Restore(database, CopyReader(), OnlyKinds("bookorbit"), clock).from(ByteArrayInputStream(copy))

    private fun mark(id: String, work: Long, note: String, changedAt: Long = 10, deleted: Boolean = false) =
        Mark(id, work, MarkKind.Highlight, false, "cfi", 0.3, "words", note, 2, "One", 3, 5, changedAt, deleted, true)

    /** One of everything a reader can make. */
    private suspend fun DuetDatabase.fill() {
        books().add("s", listOf(emma, amber), 1)
        val emma = books().search("emma").single().id
        val amber = books().search("amber").single().id
        readings().put(Reading(emma, 0.4, 1, 20, null, 4, 3, true, false))
        readings().put(Reading(amber, 1.0, finishedAt = 40, finishedOffset = 3_600_000))
        places().put(Place(emma, Place.ThisDevice, PlaceKind.Text, 0.4, "cfi", 7, "One", null, 20))
        places().put(Place(emma, "tablet", PlaceKind.Audio, 0.5, "123", null, null, "My tablet", 25, true))
        marks().put(mark("m1", emma, "a note"))
        marks().put(mark("m2", emma, "thrown away", deleted = true))
        sittings().put(Sitting("s1", amber, PlaceKind.Audio, 2, 9, 7, 0, true))
        val list = lists().make(BookList(0, "Holidays", false, 3))
        lists().put(
            listOf(
                Listed(0, list, work = amber, addedAt = 4),
                Listed(
                    0,
                    list,
                    other = others().remember(Other(0, "w7", "Persuasion", "Jane Austen", free = true)),
                    addedAt = 5
                )
            )
        )
        tastes().put(Taste(0, TasteKind.Author, "Roger Zelazny", true))
        tastes().hide(Hidden("row", "genre", 6))
        val salt = copying().worksOf(listOf(Named("Salt", "John Baker")), 1).single()
        readings().put(Reading(salt, 1.0, finishedAt = 9))
        val import = imports().start(Import(0, "kindle", "Kindle", 7, true))
        imports().put(
            listOf(
                Past(
                    0, import, "Emma (Annotated)", "J. Austen", stars = 4.5, match = Match.Found, work = emma,
                    gaveTo = emma, gaveStart = 1, gaveFinish = 2, gaveStars = 4, tookFinish = 3
                ),
                Past(0, import, "Salt", "John Baker", genres = "Science fiction", finishedAt = 9, gaveTo = salt)
            )
        )
        val same = pastBooks().all(import).last().same
        pastBooks().addSittings(listOf(PastSitting(import, same, PlaceKind.Text, 5, 8, 3, 3_600_000)))
        pastBooks().giveSittings(import)
        pastBooks().addNotes(listOf(PastNote(import, "n1", "dune|frank herbert", "words", "a note", 3)))
        connections().put(Connected("home", "bookorbit", "Home", "https://me:secret@home.example/", "me", addedAt = 8))
        connections().put(Connected("phone", "folder", "This phone", "content://books/1", addedAt = 8))
        settings().put(Setting("look", "Light"))
        settings().put(Setting("phone.copy.at", "9"))
    }

    /** Everything a reader made, with books by name, as phones number them differently. */
    private suspend fun DuetDatabase.made(): Map<String, Any?> {
        val rows = copying()
        val ids = rows.touched(0, 100).map { it.id }
        val names = rows.works((1L..100L).toList()).associate { it.id to it.title }
        val lists = rows.lists()
        return mapOf(
            "readings" to rows.readings(ids).map { names[it.work] to it.copy(work = 0) }.toSet(),
            "places" to rows.places(ids).map { names[it.work] to it.copy(work = 0, at = "") }.toSet(),
            "marks" to rows.marks(ids).map { names[it.work] to it.copy(work = 0) }.toSet(),
            "sittings" to rows.sittings(ids).map { names[it.work] to it.copy(work = 0) }.toSet(),
            "lists" to lists.map { it.copy(id = 0) },
            "listed" to lists.flatMap { rows.listed(it.id) }.map { listed ->
                Triple(
                    names[listed.work],
                    listed.other?.let { rows.others(listOf(it)).single().copy(id = 0) },
                    listed.addedAt
                )
            },
            "tastes" to rows.tastes().map { it.copy(id = 0) },
            "hidden" to rows.hidden(),
            "imports" to rows.imports().map { it.copy(id = 0) },
            "past" to
                rows.imports().flatMap { rows.past(it.id) }.map {
                    Triple(names[it.work], names[it.gaveTo], it.copy(id = 0, import = 0, work = 0, gaveTo = 0))
                },
            "past sittings" to rows.imports().flatMap { pastBooks().sittings(it.id) }.map { it.copy(import = 0) },
            "past notes" to rows.imports().flatMap { pastBooks().notes(it.id) }.map { it.copy(import = 0) }
        )
    }

    @Test
    fun `everything comes back on an empty phone, before its books do`() = runTest {
        old.fill()
        bringTo(new, copyOf(old))
        assertThat(new.made()).isEqualTo(old.made())
        assertThat(new.books().count()).isEqualTo(0)
        new.books().add("other", listOf(amber.copy(key = "a"), emma.copy(key = "b")), 30)
        assertThat(new.made()).isEqualTo(old.made())
        val back = new.books().search("emma").single()
        assertThat(new.marks().of(back.id).first().single().note).isEqualTo("a note")
        assertThat(back.openedAt).isEqualTo(20)
    }

    @Test
    fun `everything comes back on a phone that has the books`() = runTest {
        old.fill()
        new.books().add("other", listOf(amber.copy(key = "a"), emma.copy(key = "b")), 30)
        bringTo(new, copyOf(old))
        assertThat(new.made()).isEqualTo(old.made())
        assertThat(new.books().search("emma").single().openedAt).isEqualTo(20)
    }

    @Test
    fun `genres that an older copy has in codes come back by their names`() = runTest {
        old.tastes().put(Taste(0, TasteKind.Genre, "sf_horror", true))
        bringTo(new, copyOf(old))
        assertThat(new.tastes().all().first().map { it.name }).containsExactly("Horror")
    }

    @Test
    fun `bringing the same copy back twice changes nothing`() = runTest {
        old.fill()
        val copy = copyOf(old)
        repeat(2) { bringTo(old, copy) }
        new.fill()
        assertThat(old.made()).isEqualTo(new.made())
    }

    @Test
    fun `sources come without folders of the old phone and without passwords, settings without the phone's own`() =
        runTest {
            old.fill()
            val copy = copyOf(old)
            assertThat(textOf(copy)).doesNotContain("secret")
            bringTo(new, copy)
            val source = new.connections().all().first().single()
            assertThat(source.id).isEqualTo("home")
            assertThat(source.address).isEqualTo("https://home.example/")
            assertThat(new.copying().settings()).containsExactly(Setting("look", "Light"))
        }

    @Test
    fun `what was agreed on with a server comes marked as another phone's`() = runTest {
        old.shared().put(Shared("reader", "taste", "old"))
        old.shared().put(Shared("reader", Shared.copied("home"), "older"))
        new.shared().put(Shared("reader", "taste", "new"))
        bringTo(new, copyOf(old))
        assertThat(new.copying().shared()).containsExactly(
            Shared("reader", "taste", "new"),
            Shared("reader", Shared.copied("taste"), "old"),
            Shared("reader", Shared.copied("home"), "older")
        )
    }

    @Test
    fun `what the reader said of single books stays one history, and what they said here counts`() = runTest {
        suspend fun DuetDatabase.say(at: Long, vararg books: Pair<String, Double>) {
            val import = imports().start(Import(0, Import.Said, "", at, true))
            imports().put(books.map { (title, stars) -> Past(0, import, title, "J. Austen", stars = stars) })
        }
        old.say(1, "Emma" to 4.0, "Persuasion" to 3.0)
        new.say(2, "Emma" to 5.0)
        bringTo(new, copyOf(old))
        val import = new.copying().imports().single()
        assertThat(new.copying().past(import.id).map { it.title to it.stars })
            .containsExactly("Emma" to 5.0, "Persuasion" to 3.0)
    }

    @Test
    fun `a mark that a history made isn't lost with another history of that number`() = runTest {
        old.books().add("s", listOf(emma), 1)
        old.marks().put(mark("past:1:n", old.books().search("emma").single().id, "a note", changedAt = 5))
        val copy = copyOf(old)
        repeat(2) { bringTo(new, copy) }
        new.pastBooks().deleteMarks(1)
        assertThat(new.marks().of(new.copying().touched(0, 9).single().id).first().map { it.note })
            .containsExactly("a note")
        // On the phone that made it, it is still its own.
        bringTo(old, copy)
        assertThat(old.marks().of(1).first().map { it.id }).containsExactly("past:1:n")
    }

    @Test
    fun `a mark of the same history, brought here before the copy, isn't there twice`() = runTest {
        suspend fun DuetDatabase.emma() = books().search("emma").single().id
        listOf(old, new).forEach { it.books().add("s", listOf(emma), 1) }
        old.marks().put(mark("past:1:n", old.emma(), "a note", changedAt = 6))
        old.marks().put(mark("past:1:gone", old.emma(), "", changedAt = 5))
        // Without a day of its own it is made when it is brought, which says nothing against the reader's note.
        old.marks().put(mark("past:1:undated", old.emma(), "mine", changedAt = 6))
        new.marks().put(mark("past:2:undated", new.emma(), "", changedAt = 8).copy(madeAt = 8))
        new.marks().put(mark("past:2:n", new.emma(), "", changedAt = 5))
        new.marks().put(mark("past:2:gone", new.emma(), "", changedAt = 9, deleted = true))
        bringTo(new, copyOf(old))
        assertThat(new.marks().of(new.emma()).first().map { it.id to it.note })
            .containsExactly("past:2:n" to "a note", "past:2:undated" to "mine")
    }

    @Test
    fun `the newer of two stays, and what only one has is kept`() = runTest {
        suspend fun DuetDatabase.emma() = books().search("emma").single().id
        listOf(old, new).forEach { it.books().add("s", listOf(emma), 1) }
        with(old) {
            readings().put(Reading(emma(), 0.4, startedAt = 5, openedAt = 20, stars = 4, notMyTaste = true))
            places().put(Place(emma(), Place.ThisDevice, PlaceKind.Text, 0.4, "old", seenAt = 20))
            marks().put(mark("same", emma(), "older", changedAt = 10))
            marks().put(mark("gone", emma(), "x", changedAt = 40, deleted = true))
            marks().put(mark("mine", emma(), "only here"))
            settings().put(Setting("look", "Light"))
            settings().put(Setting("accent", "Plum"))
            lists().make(BookList(0, "To read", true, 3))
        }
        with(new) {
            readings().put(Reading(emma(), 0.9, startedAt = 8, openedAt = 30, stars = null, finishedAt = 30))
            places().put(Place(emma(), Place.ThisDevice, PlaceKind.Text, 0.9, "new", seenAt = 30))
            marks().put(mark("same", emma(), "newer", changedAt = 11))
            marks().put(mark("gone", emma(), "x", changedAt = 12))
            settings().put(Setting("look", "Dark"))
            lists().make(BookList(0, "Want to read", true, 4))
        }
        bringTo(new, copyOf(old))
        val id = new.books().search("emma").single().id
        assertThat(new.readings().of(id).first())
            .isEqualTo(Reading(id, 0.9, startedAt = 5, openedAt = 30, finishedAt = 30, stars = 4, notMyTaste = true))
        assertThat(new.places().of(id).first().single().at).isEqualTo("new")
        assertThat(new.marks().of(id).first().associate { it.id to it.note })
            .containsExactly("same", "newer", "mine", "only here")
        assertThat(new.copying().settings()).containsExactly(Setting("look", "Dark"), Setting("accent", "Plum"))
        assertThat(new.lists().all().first().single().name).isEqualTo("Want to read")
    }

    @Test
    fun `a place of this phone comes back as how far it was, for its file may be another one`() = runTest {
        old.fill()
        val copy = copyOf(old)
        bringTo(new, copy)
        bringTo(old, copy)
        suspend fun DuetDatabase.where() = copying().places(copying().touched(0, 9).map { it.id })
            .associate { it.device to (it.at to it.fraction) }
        assertThat(new.where()).containsExactly(Place.ThisDevice, "" to 0.4, "tablet", "123" to 0.5)
        assertThat(old.where()[Place.ThisDevice]).isEqualTo("cfi" to 0.4)
    }

    @Test
    fun `two volumes with one ISBN keep their own places and stars`() = runTest {
        fun volume(number: Int) = FoundBook("$number", "War and Peace. Volume $number", "Leo Tolstoy", epub, isbn = "1")
            .copy(isbn = "9780140444179")
        suspend fun DuetDatabase.stars() = copying().readings(copying().touched(0, 9).map { it.id }).map { it.stars }
        old.books().add("s", listOf(volume(1), volume(2)), 1)
        old.books().search(
            "war"
        ).forEachIndexed { at, work -> old.readings().put(Reading(work.id, 1.0, stars = 5 - at)) }
        new.books().add("s", listOf(volume(1)), 1)
        bringTo(new, copyOf(old))
        assertThat(new.stars()).containsExactly(5, 4).inOrder()
    }

    @Test
    fun `a book renamed since the copy is still the same one, on lists too`() = runTest {
        old.books().add("s", listOf(emma.copy(title = "Emmma")), 1)
        val id = old.books().search("emmma").single().id
        old.readings().put(Reading(id, 1.0, finishedAt = 9))
        old.sittings().put(Sitting("s1", id, PlaceKind.Text, 2, 9, 7))
        old.lists().put(listOf(Listed(0, old.lists().make(BookList(0, "Mine", madeAt = 1)), work = id, addedAt = 1)))
        val copy = copyOf(old)
        old.books().add("s", listOf(emma), 2)
        bringTo(old, copy)
        assertThat(old.readings().finished().first().map { it.work }).containsExactly(id)
        assertThat(old.copying().listed(1).map { it.work }).containsExactly(id)
    }

    @Test
    fun `sources from a file that another hand wrote are left out`() = runTest {
        fun source(id: String, address: String) =
            """{"id":"$id","kind":"bookorbit","name":"Home","address":"$address","addedAt":1}"""
        old.connections().put(Connected("home", "bookorbit", "Home", "https://home.example/", addedAt = 8))
        val bad = listOf(
            source("../../databases/bookduet.db", "https://a.example/"),
            source("", "https://b.example/"),
            source("c", "file:///data"),
            source("d", "https://d.example/")
        )
        val copy = changed(copyOf(old)) { name, text ->
            when (name) {
                "sources.json" -> bad.joinToString(",", "[", "]")
                "end.json" -> text.replace("\"sources\":1", "\"sources\":4")
                else -> text
            }
        }
        bringTo(new, copy)
        assertThat(new.copying().connected().map { it.id }).containsExactly("d")
    }

    @Test
    fun `a server is the same one however its address is written, and a key in it stays here`() = runTest {
        val address = "https://home.example/opds?apiKey=secret"
        old.connections().put(Connected("old", "bookorbit", "Home", address, "me", addedAt = 8))
        old.connections().put(Connected("root", "bookorbit", "Root", "https://root.example/", "me", addedAt = 8))
        new.connections().put(Connected("new", "bookorbit", "Home", "https://home.example/opds/", "me", addedAt = 9))
        new.connections().put(Connected("top", "bookorbit", "Root", "https://root.example", "me", addedAt = 9))
        val copy = copyOf(old)
        assertThat(textOf(copy)).doesNotContain("secret")
        bringTo(new, copy)
        assertThat(new.copying().connected().map { it.id }).containsExactly("new", "top")
    }

    @Test
    fun `lists of one name stay two`() = runTest {
        suspend fun DuetDatabase.names() = lists().all().first().associate { list ->
            list.madeAt to copying().listed(list.id).map { copying().works(listOf(it.work!!)).single().title }
        }
        old.books().add("s", listOf(emma, amber), 1)
        listOf("emma" to 3L, "amber" to 5L).forEach { (book, at) ->
            val list = old.lists().make(BookList(0, "Holidays", madeAt = at))
            old.lists().put(listOf(Listed(0, list, work = old.books().search(book).single().id, addedAt = 1)))
        }
        val before = old.names()
        // The second is here already, the first isn't.
        new.lists().make(BookList(0, "Holidays", madeAt = 5))
        val copy = copyOf(old)
        listOf(old, new).forEach { bringTo(it, copy) }
        assertThat(old.names()).isEqualTo(before)
        assertThat(new.names()).isEqualTo(before)
    }

    @Test
    fun `what the reader said of a history isn't lost to one they haven't gone through`() = runTest {
        suspend fun DuetDatabase.history(done: Boolean) {
            val import = imports().start(Import(0, "kindle", "Kindle", 7, done))
            imports().put(listOf(Past(0, import, "Emma", "J. Austen", counts = !done)))
        }
        suspend fun DuetDatabase.counts() = copying().imports().map { it.done to copying().past(it.id).single().counts }
        old.history(done = true)
        new.history(done = false)
        val (done, undone) = copyOf(old) to copyOf(new)
        bringTo(new, done)
        assertThat(new.counts()).containsExactly(true to false)
        bringTo(new, undone)
        assertThat(new.counts()).containsExactly(true to false)
    }

    @Test
    fun `a small file that unpacks to more than fits in memory is refused`() = runTest {
        suspend fun refused(part: String, megabytes: Int, start: String, rest: String, end: String) {
            val bomb = ByteArrayOutputStream().also { bytes ->
                ZipOutputStream(bytes).use { zip ->
                    if (part != "about.json") {
                        zip.putNextEntry(ZipEntry("about.json"))
                        zip.write("""{"version":1,"madeAt":1}""".toByteArray())
                    }
                    zip.putNextEntry(ZipEntry(part))
                    zip.write(start.toByteArray())
                    val piece = ByteArray(1_000_000) { 'a'.code.toByte() }
                    repeat(megabytes) { zip.write(piece) }
                    zip.write(rest.toByteArray())
                    zip.putNextEntry(ZipEntry("end.json"))
                    zip.write(end.toByteArray())
                }
            }.toByteArray()
            val problem = runCatching { CopyReader().look(ByteArrayInputStream(bomb)) }.exceptionOrNull()
            assertThat(problem).isInstanceOf(CopyProblem.Damaged::class.java)
        }
        // Only the length of one text is wrong with it.
        refused("about.json", 2, """{"version":1,"madeAt":1,"app":"""", "\"}", "{}")
        refused("settings.json", 100, """[{"name":"look","value":"""", "\"}]", """{"settings":1}""")
    }

    @Test
    fun `a large library goes piece by piece`() = runTest {
        old.books().add("s", List(1_500) { FoundBook("$it", "Book $it", "Author $it", epub) }, 1)
        val works = old.books().search("book", 1_500)
        works.forEach { old.readings().put(Reading(it.id, 0.5, openedAt = it.id)) }
        val seen = bringTo(new, copyOf(old))
        assertThat(seen.counts.books).isEqualTo(1_500)
        assertThat(new.made()["readings"]).isEqualTo(old.made()["readings"])
    }

    @Test
    fun `a file of a later version is refused, one with more to say is read`() = runTest {
        old.fill()
        val copy = copyOf(old)
        val later = changed(copy) { name, text ->
            if (name == "about.json") text.replace("\"version\":1", "\"version\":2") else text
        }
        assertThrows(CopyProblem.TooNew::class.java) { runBlocked { bringTo(new, later) } }
        val more = changed(copy, "stickers.json" to "[1]") { _, text ->
            text.replace("\"reading\":{", "\"reading\":{\"mood\":3,")
        }
        bringTo(new, more)
        assertThat(new.made()).isEqualTo(old.made())
    }

    @Test
    fun `what a history gave can be taken back after an older copy too`() = runTest {
        old.fill()
        val older = changed(copyOf(old)) { name, text ->
            if (name == "history.json") text.replace(Regex(""""gaveTo":\{[^}]*\},"""), "") else text
        }
        bringTo(new, older)
        assertThat(new.pastBooks().gave(1).map { it.title }).containsExactly("Emma (Annotated)")
    }

    @Test
    fun `a damaged file changes nothing`() = runTest {
        old.fill()
        val copy = copyOf(old)
        val damaged = listOf(
            ByteArray(0),
            "Not a zip".toByteArray(),
            copy.copyOf(copy.size / 2),
            changed(copy) { name, text -> if (name == "settings.json") text.drop(4) else text },
            changed(copy) { name, text -> if (name == "taste.json") "[]" else text },
            changed(copy) { name, text -> if (name == "books.json") text.replace("Highlight", "Doodle") else text },
            changed(copy, without = "about.json"),
            changed(copy, without = "end.json")
        )
        damaged.forEach {
            assertThrows(CopyProblem.Damaged::class.java) { runBlocked { bringTo(new, it) } }
            assertThat(new.made().values.flatMap { all -> all as Collection<*> }).isEmpty()
            assertThat(new.copying().works((1L..10L).toList())).isEmpty()
        }
    }

    private fun runBlocked(what: suspend () -> Unit) = kotlinx.coroutines.runBlocking { what() }

    private fun parts(copy: ByteArray): Map<String, String> = ZipInputStream(ByteArrayInputStream(copy)).use { zip ->
        generateSequence { zip.nextEntry }.associate { it.name to String(zip.readBytes()) }
    }

    private fun textOf(copy: ByteArray) = parts(copy).values.joinToString()

    private fun changed(
        copy: ByteArray,
        vararg more: Pair<String, String>,
        without: String? = null,
        how: (String, String) -> String = { _, text -> text }
    ): ByteArray = ByteArrayOutputStream().also { bytes ->
        ZipOutputStream(bytes).use { zip ->
            (
                parts(
                    copy
                ).mapValues { how(it.key, it.value) } + more
                ).filterKeys { it != without }.forEach { (name, text) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
            }
        }
    }.toByteArray()
}
