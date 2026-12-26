package org.bookduet.library

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.bookduet.sources.Folders
import org.bookduet.sources.Source
import org.bookduet.sources.SourceKind
import org.bookduet.sources.Sources
import org.bookduet.store.Connected
import org.bookduet.store.Copy
import org.bookduet.store.DuetDatabase
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A file that another app shares, on a phone that already has folders. */
@RunWith(RobolectricTestRunner::class)
class BroughtFilesTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val database = Room.inMemoryDatabaseBuilder(context, DuetDatabase::class.java).build()
    private val scope = CoroutineScope(Dispatchers.Default)
    private val phone = Phone()
    private val brought = BroughtFiles(context, phone, database.books(), database.connections(), scope)

    @After
    fun close() {
        scope.cancel()
        database.close()
    }

    private suspend fun bring(name: String) = File(context.cacheDir, name).run {
        writeText("what is in it")
        brought.bring(Uri.fromFile(this).toString(), name)
    }

    private fun kept() = context.filesDir.resolve("brought").walk().filter { it.isFile }.map { it.name }.toList()

    @Test
    fun `a book that comes while the folders are looked through is a book`() = runBlocking<Unit> {
        // That check has been in our folder already, and who asks for another only waits for it.
        phone.checks = listOf({}, ::findAll)
        assertThat(bring("alice.epub")).isInstanceOf(Brought.Book::class.java)
        assertThat(database.books().search("alice.epub")).hasSize(1)
        assertThat(kept()).containsExactly("alice.epub")
    }

    @Test
    fun `what no check finds a book in isn't kept`() = runBlocking<Unit> {
        phone.checks = listOf({}, {})
        assertThat(bring("photo.jpg")).isEqualTo(Brought.NoBook)
        assertThat(kept()).isEmpty()
    }

    private suspend fun findAll() {
        val found = phone.folder.listFiles().orEmpty().map {
            FoundBook(it.name, it.name, "", listOf(FoundFile("epub", saved = Uri.fromFile(it).toString())))
        }
        database.books().add("phone", found, 1)
    }

    /** The folders of this phone. Each check does the next of [checks]. */
    private class Phone : Sources, SourceKind, Source, Folders {
        var checks = emptyList<suspend () -> Unit>()
        lateinit var folder: File

        override val id = "folders"
        override val shown = SourceKind.Shown(0, 0, 0, SourceKind.Group.Phone)
        override val signIn = null
        override suspend fun connect(answers: SourceKind.Answers) = error("unused")
        override fun open(connected: Connected, secrets: Map<String, String>) = this

        override val kinds = setOf<SourceKind>(this)
        override val connected = flowOf(listOf(Connected("phone", "folders", "This phone", addedAt = 1)))
        override suspend fun source(id: String) = this
        override suspend fun connect(kind: String, answers: SourceKind.Answers, change: String?) = error("unused")
        override suspend fun check(id: String?) {
            val now = checks.first()
            checks = checks.drop(1)
            now()
        }

        override fun books() = emptyFlow<List<FoundBook>>()
        override suspend fun open(copy: Copy) = error("unused")
        override val folders = this

        override fun all() = flowOf(emptyList<Folders.Folder>())
        override suspend fun add(address: String) {
            folder = File(checkNotNull(Uri.parse(address).path))
        }

        override suspend fun remove(address: String) = Unit
    }
}
