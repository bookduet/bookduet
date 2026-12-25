package org.bookduet.source.phone

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.system.measureTimeMillis
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.bookduet.sources.ConnectedSources
import org.bookduet.sources.FreeLibraries
import org.bookduet.sources.Opened
import org.bookduet.sources.Reach
import org.bookduet.sources.Secrets
import org.bookduet.sources.SourceKind
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.open
import org.bookduet.store.Copy
import org.bookduet.store.DuetDatabase
import org.bookduet.store.Refused.Why
import org.bookduet.store.isAudio
import org.bookduet.testing.TestFolders
import org.bookduet.testing.lockedByAdobe
import org.bookduet.testing.lockedByAmazon
import org.bookduet.testing.sample
import org.bookduet.testing.zipWith
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowParcelFileDescriptor

/** From folders to books in the database, the way the app does it. */
@RunWith(RobolectricTestRunner::class)
class PhoneSourceTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val files = Robolectric.buildContentProvider(TestFolders::class.java).create(TestFolders.Info).get()
    private val database = Room.inMemoryDatabaseBuilder(context, DuetDatabase::class.java).build()
    private val books = database.books()
    private var now = 1L
    private val clock = object : Clock() {
        override fun getZone() = ZoneOffset.UTC
        override fun withZone(zone: ZoneId) = this
        override fun instant(): Instant = Instant.ofEpochMilli(now++)
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val kind = PhoneKind(
        context,
        database.connections(),
        database.folderFiles(),
        books,
        scope
    )
    private val sources = sources()
    private lateinit var id: String

    @After
    fun close() {
        runBlocking { scope.coroutineContext.job.cancelAndJoin() }
        database.close()
    }

    private fun sources(): ConnectedSources {
        val connections = database.connections()
        val reach = Reach(OkHttpClient(), connections, NoSecrets, lazy { sources })
        val free = FreeLibraries(emptySet(), database.settings(), context)
        val answers = database.answers()
        return ConnectedSources(setOf(kind), connections, free, books, answers, NoSecrets, reach, clock, scope)
    }

    private suspend fun pick(folder: String) {
        val answers = SourceKind.Answers(SourceKind.Way.Password, files.picked(folder))
        id = sources.connect(kind.id, answers).id
        sources.check(id)
    }

    private suspend fun folders() = checkNotNull(sources.source(id)?.folders)

    private suspend fun copies(title: String): List<Copy> = books.search(title).flatMap { books.copies(it.id) }

    private suspend fun problem() = sources.connected.first().single().problem

    private fun timesOpened() = files.opened.values.sumOf { it.get() }

    @Test
    fun `text and sound of one book become one work, each opened where it is`() = runBlocking<Unit> {
        files.put("Books/Carroll/alice.epub", sample("alice.epub"))
        files.put("Books/Listen/alice.m4b", sample("alice.m4b"))
        files.put("Books/Listen/notes.txt", ByteArray(3))
        pick("Books")
        val work = books.search("alice").single()
        assertThat(work.title to work.author).isEqualTo("Alice's Adventures in Wonderland" to "Lewis Carroll")
        assertThat(work.minutes to work.pages).isEqualTo(1 to 1)
        assertThat(File(work.cover!!).exists()).isTrue()
        val copies = books.copies(work.id)
        assertThat(copies.map { it.format }).containsExactly("epub", "m4b")
        assertThat(copies.single { it.isAudio }.narrator).isEqualTo("Nora Reader")
        copies.forEach { copy ->
            val opened = sources.open(copy) as Opened.Here
            assertThat(opened.address).isEqualTo(copy.saved)
            context.contentResolver.openInputStream(Uri.parse(opened.address))!!.use {
                assertThat(it.readBytes()).isEqualTo(sample("alice.${copy.format}"))
            }
        }
    }

    @Test
    fun `a folder taken out is given back to Android at the next start, not before`() = runBlocking<Unit> {
        files.put("Books/alice.epub", sample("alice.epub"))
        val folder = files.picked("Books")
        val permissions = context.contentResolver
        permissions.takePersistableUriPermission(Uri.parse(folder), Intent.FLAG_GRANT_READ_URI_PERMISSION)
        pick("Books")
        folders().remove(folder)
        // The reader may still undo it.
        assertThat(permissions.persistedUriPermissions).hasSize(1)
        sources().source(id)
        withTimeout(5_000) { while (permissions.persistedUriPermissions.isNotEmpty()) delay(10) }
    }

    @Test
    fun `a folder of parts is one book, and its parts are in order`() = runBlocking<Unit> {
        files.put("Books/Каштанка/10. Конец.mp3", sample("kashtanka/2.mp3"))
        files.put("Books/Каштанка/2. Начало.mp3", sample("kashtanka/1.mp3"))
        pick("Books")
        val copy = copies("Каштанка").single()
        assertThat(copy.narrator).isEqualTo("Иван Чтец")
        assertThat(copy.minutes).isEqualTo(1)
        val parts = (sources.open(copy) as Opened.Parts).parts
        assertThat(parts.map { it.title }).containsExactly("Дурное поведение", "Таинственный незнакомец").inOrder()
        assertThat(parts.map { (it.millis!! + 500) / 1_000 }).containsExactly(30L, 60L).inOrder()
        assertThat(books.search("Каштанка").single().author).isEqualTo("Антон Чехов")
    }

    @Test
    fun `discs are parts of the folder around them`() = runBlocking<Unit> {
        files.put("Books/Poe/The Raven/CD2/1.aac", sample("raven.aac"))
        files.put("Books/Poe/The Raven/CD1/1.aac", sample("raven.aac"))
        files.put("Books/Poe/The Raven/CD1/text/raven.epub", sample("alice.epub"))
        pick("Books")
        val copy = copies("raven").single()
        assertThat((sources.open(copy) as Opened.Parts).parts).hasSize(2)
        assertThat(books.search("raven").single().author).isEqualTo("Poe")
        assertThat(copies("alice")).hasSize(1)
    }

    @Test
    fun `a zipped FictionBook is handed over unzipped`() = runBlocking<Unit> {
        files.put("Books/Чехов - Каштанка.fb2.zip", sample("kashtanka.fb2.zip"))
        pick("Books")
        val copy = copies("Каштанка").single()
        assertThat(copy.format).isEqualTo("fb2")
        val opened = sources.open(copy) as Opened.Here
        assertThat(File(opened.address).readBytes()).isEqualTo(sample("kashtanka.fb2"))
    }

    @Test
    fun `only what is new or changed is opened again`() = runBlocking<Unit> {
        repeat(3) { files.put("Books/$it.epub", titled("Book $it")) }
        pick("Books")
        assertThat(timesOpened()).isEqualTo(3)
        sources.check(id)
        assertThat(timesOpened()).isEqualTo(3)

        files.put("Books/1.epub", titled("Changed"), changedAt = 2_000)
        files.put("Books/more/3.epub", titled("New"))
        files.delete("Books/2.epub")
        sources.check(id)
        assertThat(timesOpened()).isEqualTo(5)
        assertThat(listOf("Book 0", "Book 1", "Book 2", "Changed", "New").map { copies(it).size })
            .containsExactly(1, 0, 0, 1, 1).inOrder()
        assertThat(database.folderFiles().keys(id).filter { it.endsWith(".epub") }).hasSize(3)
    }

    @Test
    fun `a card that is out for a while takes no books with it`() = runBlocking<Unit> {
        files.put("Card/alice.epub", sample("alice.epub"))
        files.put("Books/raven.mp3", sample("raven.mp3"))
        pick("Card")
        folders().add(files.picked("Books"))
        files.out += "Card"
        sources.check(id)
        assertThat(copies("alice")).hasSize(1)
        assertThat(copies("raven")).hasSize(1)
        assertThat(problem()).isNotNull()
        assertThat(folders().all().first().map { it.name to it.there })
            .containsExactly("Books" to true, "Card" to false).inOrder()
        files.out.clear()
        files.delete("Card/alice.epub")
        sources.check(id)
        assertThat(problem()).isNull()
        assertThat(copies("alice")).isEmpty()
    }

    @Test
    fun `a folder that is taken out takes its books, and can come back`() = runBlocking<Unit> {
        files.put("Books/alice.epub", sample("alice.epub"))
        files.put("Download/raven.mp3", sample("raven.mp3"))
        pick("Books")
        folders().add(files.picked("Download"))
        folders().add(files.picked("Download"))
        sources.check(id)
        assertThat(folders().all().first().map { it.name }).containsExactly("Books", "Download").inOrder()
        folders().remove(files.picked("Books"))
        sources.check(id)
        assertThat(copies("alice")).isEmpty()
        folders().add(files.picked("Books"))
        sources.check(id)
        assertThat(copies("alice")).hasSize(1)
        assertThat(folders().all().first().map { it.name }).containsExactly("Books", "Download").inOrder()
        listOf("Books", "Download").forEach { folders().remove(files.picked(it)) }
        sources.check(id)
        assertThat(books.count()).isEqualTo(0)
    }

    @Test
    fun `a folder inside another one adds nothing twice`() = runBlocking<Unit> {
        files.put("Books/Каштанка/1.mp3", sample("kashtanka/1.mp3"))
        files.put("Books/Каштанка/2.mp3", sample("kashtanka/2.mp3"))
        files.put("Books/Каштанка/k.fb2", sample("kashtanka.fb2"))
        pick("Books")
        folders().add(files.picked("Books/Каштанка"))
        sources.check(id)
        assertThat(copies("Каштанка")).hasSize(2)
        assertThat(problem()).isNull()
    }

    @Test
    fun `what can't be opened is told apart, with its name`() = runBlocking<Unit> {
        files.put("Books/Dune.azw", lockedByAmazon(sample("alice.azw3")))
        files.put("Books/Emma.epub", lockedByAdobe(sample("alice.epub")))
        files.put("Books/old-scan.fb2", sample("kashtanka.fb2").copyOf(700))
        pick("Books")
        val refused = database.connections().refused().first()
        assertThat(refused.map { it.name to it.why }).containsExactly(
            "Dune.azw" to Why.ProtectedByAmazon,
            "Emma.epub" to Why.ProtectedByAdobe,
            "old-scan.fb2" to Why.Damaged
        )
        assertThat(refused.first().author).isEqualTo("Lewis Carroll")
        assertThat(books.count()).isEqualTo(0)
        files.put("Books/old-scan.fb2", sample("kashtanka.fb2"), changedAt = 2_000)
        sources.check(id)
        assertThat(database.connections().refused().first()).hasSize(2)
    }

    @Test
    fun `the first books are there before the last are read`() = runBlocking<Unit> {
        repeat(250) { files.put("Books/$it.epub", titled("Book $it")) }
        pick("Books")
        val source = checkNotNull(sources.source(id))
        assertThat(source.books().take(1).toList().single()).hasSize(100)
        assertThat(books.count()).isEqualTo(250)
    }

    @Test
    fun `a book that is gone says so`() = runBlocking<Unit> {
        files.put("Books/alice.epub", sample("alice.epub"))
        pick("Books")
        val copy = copies("alice").single()
        files.delete("Books/alice.epub")
        assertThat(problemOfOpening(copy)).isInstanceOf(SourceProblem.NotFound::class.java)
    }

    private fun problemOfOpening(copy: Copy) = runBlocking { runCatching { sources.open(copy) }.exceptionOrNull() }

    @Test
    fun `a file that can't be read now is tried again, and isn't damaged`() = runBlocking<Unit> {
        files.put("Books/alice.epub", sample("alice.epub"))
        files.put("Books/dune.epub", titled("Dune"))
        files.shut += "Books/alice.epub"
        pick("Books")
        assertThat(database.connections().refused().first()).isEmpty()
        assertThat(problem()).isNotNull()
        assertThat(copies("dune")).hasSize(1)
        files.shut.clear()
        sources.check(id)
        assertThat(copies("alice")).hasSize(1)
        assertThat(problem()).isNull()
        // It changed in a cloud, and there is no network.
        files.put("Books/alice.epub", titled("Alice"), changedAt = 2_000)
        files.shut += "Books/alice.epub"
        sources.check(id)
        assertThat(copies("wonderland")).hasSize(1)
    }

    @Test
    fun `a full phone doesn't make a book a damaged one`() = runBlocking<Unit> {
        val covers = File(context.filesDir, "covers").apply { writeText("No picture can be kept here") }
        files.put("Books/alice.epub", sample("alice.epub"))
        pick("Books")
        assertThat(database.connections().refused().first()).isEmpty()
        covers.delete()
        sources.check(id)
        assertThat(File(books.search("alice").single().cover!!).exists()).isTrue()
    }

    @Test
    fun `a small file with a huge text is a book like others`() = runBlocking<Unit> {
        files.put("Books/bomb.epub", titled("Bomb</title><description>${"x".repeat(3_000_000)}</description><title>"))
        pick("Books")
        sources.check(id)
        val work = books.search("bomb").single()
        assertThat(work.about!!.length).isLessThan(50_000)
    }

    @Test
    fun `two audiobooks of one album in a folder stay two`() = runBlocking<Unit> {
        listOf("Dune 1", "Dune 2", "Emma 1", "Emma 2").forEach { files.put("Books/All/$it.m4b", sample("alice.m4b")) }
        pick("Books")
        val parts = copies("alice").map { (sources.open(it) as Opened.Parts).parts.map { part -> part.from } }
        assertThat(parts.map { it.size }).containsExactly(2, 2)
    }

    /** A cloud sends a stream, whose length no one knows. */
    @Implements(ParcelFileDescriptor::class)
    class FromCloud : ShadowParcelFileDescriptor() {
        @Implementation
        public override fun getStatSize() = -1L
    }

    @Test
    @Config(shadows = [FromCloud::class])
    fun `a book in a cloud is only fetched by who reads it`() = runBlocking<Unit> {
        files.put("Books/alice.epub", sample("alice.epub"))
        pick("Books")
        assertThat(copies("alice")).hasSize(1)
        val before = context.cacheDir.list()!!.size
        // Copying would need a place to copy to.
        context.cacheDir.setWritable(false)
        try {
            assertThat(sources.open(copies("alice").single())).isInstanceOf(Opened.Here::class.java)
        } finally {
            context.cacheDir.setWritable(true)
        }
        assertThat(context.cacheDir.list()).hasLength(before)
        val broken = object : InputStream() {
            override fun read() = throw IOException("No network")
        }
        assertThrows(IOException::class.java) { broken.copiedTo(context.cacheDir) }
        assertThat(context.cacheDir.list()).hasLength(before)
    }

    @Test
    fun `a small zip that would fill the phone isn't a book, nor is a broken one opened`() = runBlocking<Unit> {
        val (start, end) = String(sample("kashtanka.fb2"), Cyrillic).split("</body>", limit = 2)
        val spaces = ByteArray(1 shl 20) { ' '.code.toByte() }
        val bomb = zipOf("bomb.fb2") { to ->
            to.write(start.toByteArray(Cyrillic))
            repeat(300) { to.write(spaces) }
            to.write("</body>$end".toByteArray(Cyrillic))
        }
        files.put("Books/bomb.fb2.zip", bomb)
        files.put("Books/Чехов - Каштанка.fb2.zip", sample("kashtanka.fb2.zip"))
        pick("Books")
        assertThat(database.connections().refused().first().single().name).isEqualTo("bomb.fb2.zip")
        val copy = copies("Каштанка").single()
        files.put("Books/Чехов - Каштанка.fb2.zip", sample("kashtanka.fb2.zip").copyOf(300))
        assertThat(problemOfOpening(copy)).isInstanceOf(SourceProblem::class.java)
        assertThat(File(context.cacheDir, "unzipped").list().orEmpty()).isEmpty()
    }

    private fun zipOf(name: String, write: (OutputStream) -> Unit) = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use {
            it.putNextEntry(ZipEntry(name))
            write(it)
        }
    }.toByteArray()

    @Test
    fun `pictures go with their books`() = runBlocking<Unit> {
        files.put("Books/alice.epub", sample("alice.epub"))
        files.put("Books/kashtanka.fb2", sample("kashtanka.fb2"))
        pick("Books")
        val pictures = File(context.filesDir, "covers")
        assertThat(pictures.list()).hasLength(2)
        files.delete("Books/alice.epub")
        repeat(2) { sources.check(id) }
        assertThat(pictures.list()).hasLength(1)
    }

    /** A phone is several times slower than the machine of this test, and each question to Android costs it more. */
    @Test
    fun `20,000 books are looked through in seconds when little changed`() = runBlocking<Unit> {
        val book = String(sample("kashtanka.fb2"), Cyrillic)
        repeat(20_000) {
            val text = book.replace("<book-title>", "<book-title>Том $it ")
            files.put("Books/${it / 200}/$it.fb2", text.toByteArray(Cyrillic))
        }
        println("First: ${measureTimeMillis { pick("Books") }} ms")
        files.put("Books/7/new.epub", sample("alice.epub"))
        val taken = measureTimeMillis { sources.check(id) }
        println("Again: $taken ms")
        assertThat(copies("alice")).hasSize(1)
        assertThat(timesOpened()).isEqualTo(20_001)
        assertWithMessage("milliseconds").that(taken).isLessThan(20_000)
    }

    private fun titled(title: String) = zipWith(
        sample("alice.epub"),
        "OPS/book.opf" to "<package><metadata><title>$title</title><creator>Ann Lee</creator></metadata></package>"
    )

    private object NoSecrets : Secrets {
        override suspend fun of(source: String) = emptyMap<String, String>()
        override suspend fun keep(source: String, secrets: Map<String, String>) = Unit
        override suspend fun forget(source: String) = Unit
    }

    @Test
    fun `a folder of the app's own is read like the others, and its files opened by their path`() = runBlocking<Unit> {
        files.put("Books/town.epub", sample("town.epub"))
        pick("Books")
        val own = File(context.filesDir, "brought").apply { mkdirs() }
        File(own, "alice.epub").writeBytes(sample("alice.epub"))
        folders().add(Uri.fromFile(own).toString())
        sources.check(id)
        val copy = copies("alice").single()
        assertThat((sources.open(copy) as Opened.Here).address).isEqualTo(File(own, "alice.epub").path)
        assertThat(books.count()).isEqualTo(2)
        assertThat(problem()).isNull()
    }
}
