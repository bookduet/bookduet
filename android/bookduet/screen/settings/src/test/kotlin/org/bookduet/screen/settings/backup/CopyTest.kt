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
import org.bookduet.store.Other
import org.bookduet.store.Past
import org.bookduet.store.PastNote
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.bookduet.store.Reading
import org.bookduet.store.Setting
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
        val import = imports().start(Import(0, "kindle", "Kindle", 7, true))
        imports().put(
            listOf(
                Past(
                    0, import, "Emma (Annotated)", "J. Austen", stars = 4.5, match = Match.Found, work = emma,
                    gaveStart = 1, gaveFinish = 2, gaveStars = 4
                )
            )
        )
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
            "places" to rows.places(ids).map { names[it.work] to it.copy(work = 0) }.toSet(),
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
                    names[it.work] to
                        it.copy(id = 0, import = 0, work = 0)
                },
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
