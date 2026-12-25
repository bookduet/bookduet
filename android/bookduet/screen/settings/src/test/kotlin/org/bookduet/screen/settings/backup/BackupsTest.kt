package org.bookduet.screen.settings.backup

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.bookduet.library.Settings
import org.bookduet.nav.Outside
import org.bookduet.nav.PickedFile
import org.bookduet.screen.settings.MovedClock
import org.bookduet.screen.settings.OnlyKinds
import org.bookduet.screen.settings.newDatabase
import org.bookduet.server.Kept
import org.bookduet.server.ServerCopy
import org.bookduet.store.DuetDatabase
import org.bookduet.store.Taste
import org.bookduet.store.TasteKind
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Two phones and the one copy their server keeps. */
@RunWith(RobolectricTestRunner::class)
class BackupsTest {

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val clock = MovedClock()
    private val server = OneCopy()
    private val lost = Phone("lost")
    private val new = Phone("new")

    @After
    fun close() = listOf(lost, new).forEach { it.database.close() }

    /** A phone that has made one thing. */
    private inner class Phone(private val name: String) {
        val database: DuetDatabase = newDatabase()
        val settings = Settings(database.settings())
        val backups = Backups(
            app,
            CopyWriter(database, clock),
            CopyReader(),
            Restore(database, CopyReader(), OnlyKinds(), clock),
            server,
            settings,
            clock
        )

        suspend fun likes(what: String = name) = database.tastes().put(Taste(0, TasteKind.Genre, what, true))

        suspend fun liked() = database.copying().tastes().map { it.name }

        suspend fun night(): Sent {
            clock.at = clock.at.plusSeconds(24 * 3_600)
            return backups.keepOnServer()
        }
    }

    private class OneCopy : ServerCopy {
        var kept: Kept? = Kept.None

        /** Whether the phone hears that its copy arrived. */
        var answers = true

        /** Whether it takes anything in. */
        var works = true
        var replaced = false

        override suspend fun keep(at: Long, replacing: Boolean, open: () -> InputStream): Boolean {
            if (!works) return false
            replaced = replacing
            kept = Kept.Copy(at, open().use { it.readBytes() })
            return answers
        }

        override suspend fun kept() = kept
    }

    private suspend fun onServer(): List<String> = newDatabase().run {
        val copy = server.kept as Kept.Copy
        Restore(this, CopyReader(), OnlyKinds(), clock).from(ByteArrayInputStream(copy.bytes))
        copying().tastes().map { it.name }.also { close() }
    }

    @Test
    fun `a new phone's empty copy leaves the full one alone until the reader brought it back`() = runTest {
        lost.likes("Mystery")
        assertThat(lost.night()).isEqualTo(Sent.Done)
        assertThat(lost.night()).isEqualTo(Sent.Done)
        repeat(2) { assertThat(new.night()).isEqualTo(Sent.Asks) }
        assertThat(onServer()).containsExactly("Mystery")

        new.backups.bringBack(new.backups.onServer()!!.chosen!!)
        new.likes("Poetry")
        assertThat(new.night()).isEqualTo(Sent.Done)
        assertThat(onServer()).containsExactly("Mystery", "Poetry")
        // The first phone is asked in its turn.
        assertThat(lost.night()).isEqualTo(Sent.Asks)
    }

    @Test
    fun `the reader can say that the other phone's copy may go`() = runTest {
        lost.likes()
        val _ = lost.night()
        new.likes()
        assertThat(new.backups.keepOnServer(replacing = true)).isEqualTo(Sent.Done)
        assertThat(onServer()).containsExactly("new")
        // The server is told, or it would take the smaller copy for an accident.
        assertThat(server.replaced).isTrue()
        assertThat(new.night()).isEqualTo(Sent.Done)
        assertThat(server.replaced).isFalse()
    }

    @Test
    fun `a copy that didn't get through replaced nothing, so the reader is asked again`() = runTest {
        lost.likes()
        val _ = lost.night()
        server.works = false
        clock.at = clock.at.plusSeconds(1)
        assertThat(new.backups.keepOnServer(replacing = true)).isEqualTo(Sent.Later)
        server.works = true
        assertThat(new.night()).isEqualTo(Sent.Asks)
        assertThat(onServer()).containsExactly("lost")
    }

    @Test
    fun `nothing is sent while the server doesn't say what it has`() = runTest {
        server.kept = null
        assertThat(new.night()).isEqualTo(Sent.Later)
        assertThat(server.kept).isNull()
    }

    @Test
    fun `a copy that arrived unheard is still this phone's own`() = runTest {
        server.answers = false
        repeat(3) { assertThat(new.night()).isEqualTo(Sent.Later) }
        server.answers = true
        assertThat(new.night()).isEqualTo(Sent.Done)
    }

    @Test
    fun `a later app's copy is told of and stays`() = runTest {
        val bytes = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use {
                it.putNextEntry(ZipEntry("about.json"))
                it.write("""{"version":99,"madeAt":1}""".toByteArray())
            }
        }.toByteArray()
        server.kept = Kept.Copy(5, bytes)
        assertThat(new.backups.onServer()).isEqualTo(ServersCopy(5, null, tooNew = true))
        assertThat(new.night()).isEqualTo(Sent.Asks)
        assertThat((server.kept as Kept.Copy).at).isEqualTo(5)
    }

    @Test
    fun `a file that is gone and a disk that is full are told of, not thrown at the app`() = runTest {
        lost.likes()
        val file = File(app.cacheDir, "copy.zip")
        val outside = object : Outside by NoOutside {
            override suspend fun file(vararg types: String) = PickedFile(Uri.fromFile(file).toString(), "copy.zip")

            override suspend fun save(name: String, type: String, write: suspend (OutputStream) -> Unit): Boolean =
                throw IOException("No space left on device")
        }
        file.outputStream().use { CopyWriter(lost.database, clock).write(it) }
        val chosen = new.backups.choose(outside)!!
        file.delete()
        assertThat(runCatching { new.backups.bringBack(chosen) }.exceptionOrNull())
            .isInstanceOf(CopyProblem.NotRead::class.java)
        assertThat(new.liked()).isEmpty()
        assertThat(runCatching { lost.backups.saveTo(outside) }.exceptionOrNull())
            .isInstanceOf(CopyProblem.NotSaved::class.java)
        assertThat(lost.backups.last.first()).isEqualTo(0)
    }

    private object NoOutside : Outside {
        override fun open(address: String) = error("Not asked")

        override suspend fun folder() = error("Not asked")

        override suspend fun file(vararg types: String) = error("Not asked")

        override suspend fun save(name: String, type: String, bytes: ByteArray) = error("Not asked")

        override suspend fun share(name: String, type: String, bytes: ByteArray) = error("Not asked")

        override fun share(text: String) = error("Not asked")

        override fun translate(text: String) = error("Not asked")

        override fun phoneSettings(action: String) = error("Not asked")

        override fun free() = 0L

        override suspend fun allow(permission: String) = error("Not asked")
    }
}
