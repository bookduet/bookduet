package org.bookduet.store

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Nothing the phone remembers is lost when the app is brought up to date, from every version there was. */
@RunWith(RobolectricTestRunner::class)
class UpgradeTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun `books of the first version are there in this one`() = runBlocking<Unit> {
        val file = context.getDatabasePath("bookduet.db").also { it.parentFile!!.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { old ->
            tablesOf(version = 1).forEach(old::execSQL)
            old.execSQL(
                "INSERT INTO works (id, title, author, addedAt, sortTitle, sortAuthor, score, ratings, gone) " +
                    "VALUES (7, 'War and Peace', 'Leo Tolstoy', 1, 'war and peace', 'leo tolstoy', 4.5, 90, 0)"
            )
            old.version = 1
        }
        val database = DuetDatabase.open(context)
        val war = database.books().work(7).first()!!
        assertThat(war.run { Triple(title, score, scoredAt) }).isEqualTo(Triple("War and Peace", 4.5, null))
        // A few at a time, so that a large library doesn't stop the app.
        assertThat(database.nexts().yours(listOf("War and Peace (Classics)" to "Leo Tolstoy"))).isEmpty()
        assertThat(database.nexts().fillCalled(1)).isTrue()
        assertThat(database.nexts().fillCalled(1)).isFalse()
        assertThat(database.nexts().yours(listOf("War and Peace (Classics)" to "Leo Tolstoy"))).containsExactly(0, 7L)
        database.close()
    }

    @Test
    fun `books of the second version have their place, their authors and readable genres`() = runBlocking<Unit> {
        val file = context.getDatabasePath("bookduet.db").also { it.parentFile!!.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { old ->
            tablesOf(version = 2).forEach(old::execSQL)
            fun book(id: Int, author: String, score: Double?, ratings: Int) = old.execSQL(
                "INSERT INTO works (id, title, author, addedAt, sortTitle, sortAuthor, same, score, ratings, gone) " +
                    "VALUES (?, 'Book', ?, 1, 'book', ?, 'same', ?, ?, 0)",
                arrayOf<Any?>(id, author, plainText(author), score, ratings)
            )
            book(1, "Leo Tolstoy", 4.5, 1000)
            book(2, "1314.pdf", 4.9, 10)
            book(3, "...", null, 0)
            old.execSQL("UPDATE works SET genres = 'sf_fantasy\nsf' WHERE id = 1")
            old.execSQL("UPDATE works SET genres = 'other' WHERE id = 2")
            book(4, "gone.pdf", null, 0)
            old.execSQL("UPDATE works SET gone = 1 WHERE id = 4")
            val said = listOf(
                "sf_fantasy" to 1, "Fantasy" to 1, "sf_horror" to 0, "Quiet" to 1, "sf_cyberpunk" to 0, "sf_humor" to 0
            )
            said.forEach { (name, liked) ->
                old.execSQL("INSERT INTO tastes (kind, name, liked) VALUES ('Genre', '$name', $liked)")
            }
            old.execSQL("INSERT INTO tastes (kind, name, liked) VALUES ('Author', 'sf', 1)")
            old.version = 2
        }
        val database = DuetDatabase.open(context)
        val works = List(3) { database.books().work(it + 1L).first()!! }
        // It may come back with its source.
        assertThat(database.books().work(4).first()!!.run { author to same }).isEqualTo("" to null)
        assertThat(database.tastes().all().first().map { Triple(it.kind, it.name, it.liked) }).containsExactly(
            Triple(TasteKind.Genre, "Fantasy", true),
            Triple(TasteKind.Genre, "Horror", false),
            // Who never wants one kind of science fiction, or the funny one, may want the rest.
            Triple(TasteKind.Genre, "Cyberpunk", false),
            Triple(TasteKind.Genre, "Quiet", true),
            Triple(TasteKind.Author, "sf", true)
        )
        assertThat(works.map { it.worth }).containsExactly(4.0, worthOf(4.9, 10), null).inOrder()
        assertThat(works.map { it.author }).containsExactly("Leo Tolstoy", "", "").inOrder()
        assertThat(works.map { it.sortAuthor }).containsExactly("leo tolstoy", "", "").inOrder()
        assertThat(works.map { it.same }).containsExactly("same", null, null).inOrder()
        assertThat(works.map { it.genres }).containsExactly("Fantasy\nScience fiction", null, null).inOrder()
        assertThat(database.nexts().bestUnread(3)).containsExactly(1L, 2L, 3L).inOrder()
        database.close()
    }

    @Test
    fun `what a history of the third version gave can still be taken back`() = runBlocking<Unit> {
        val file = context.getDatabasePath("bookduet.db").also { it.parentFile!!.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { old ->
            tablesOf(version = 3).forEach(old::execSQL)
            old.execSQL(
                "INSERT INTO works (id, title, author, addedAt, sortTitle, sortAuthor, same, called, ratings, gone) " +
                    "VALUES (7, 'Emma', 'Jane Austen', 1, 'emma', 'jane austen', 'emma', 'old', 0, 0)"
            )
            old.execSQL("INSERT INTO imports (id, format, `from`, at, done) VALUES (1, 'kindle', 'Kindle', 1, 1)")
            fun past(title: String, gave: Long?) = old.execSQL(
                "INSERT INTO past (import, title, author, finishedAt, finished, opened, forChildren, counts, " +
                    "`match`, work, same, gaveFinish) VALUES (1, ?, 'Jane Austen', 5, 1, 1, 0, 1, 'Found', 7, ?, ?)",
                arrayOf<Any?>(title, title, gave)
            )
            past("Emma", 5)
            past("Persuasion", null)
            old.version = 3
        }
        val database = DuetDatabase.open(context)
        assertThat(database.pastBooks().all(1).map { it.title to it.gaveTo })
            .containsExactly("Emma" to 7L, "Persuasion" to null)
        assertThat(database.pastBooks().sittings(1)).isEmpty()
        // The rules for names are better now, so all are looked at again.
        assertThat(database.nexts().fillCalled(1)).isTrue()
        database.close()
    }

    @Test
    fun `the fourth version has agreed on nothing with our server yet`() = runBlocking<Unit> {
        val file = context.getDatabasePath("bookduet.db").also { it.parentFile!!.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { old ->
            tablesOf(version = 4).forEach(old::execSQL)
            old.execSQL("INSERT INTO settings (name, value) VALUES ('taste.words', 'dry humour')")
            old.version = 4
        }
        val database = DuetDatabase.open(context)
        assertThat(database.settings().all().first().single().value).isEqualTo("dry humour")
        assertThat(database.shared().of("a", "taste")).isNull()
        database.shared().put(Shared("a", "taste", "{}"))
        assertThat(database.shared().of("a", "taste")).isEqualTo("{}")
        database.close()
    }

    /** What Room wrote down when that version was current. */
    private fun tablesOf(version: Int): List<String> {
        val written = "/org.bookduet.store.DuetDatabase/$version.json"
        val all = JSONObject(javaClass.getResource(written)!!.readText()).getJSONObject("database")
        val tables = all.getJSONArray("entities").objects().flatMap { table ->
            val name = table.getString("tableName")
            val indices = table.optJSONArray("indices")?.objects().orEmpty()
            (listOf(table) + indices).map { it.getString("createSql").replace("\${TABLE_NAME}", name) }
        }
        val views = all.getJSONArray("views").objects()
            .map { it.getString("createSql").replace("\${VIEW_NAME}", it.getString("viewName")) }
        val setup = all.getJSONArray("setupQueries")
        return tables + views + List(setup.length(), setup::getString)
    }

    private fun JSONArray.objects() = List(length(), ::getJSONObject)
}
