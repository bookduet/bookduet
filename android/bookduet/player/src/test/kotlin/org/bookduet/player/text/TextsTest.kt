package org.bookduet.player.text

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.io.File
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.bookduet.sources.Opened
import org.bookduet.sources.Saver
import org.bookduet.sources.SourceProblem
import org.bookduet.store.Copy
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class TextsTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private var address = ""
    private val texts = Texts(
        app,
        object : Saver {
            override suspend fun here(copy: Copy) = Opened.Here(address)
            override suspend fun save(copies: List<Copy>) = Unit
            override suspend fun stop(copy: Long) = Unit
            override suspend fun remove(copies: List<Copy>) = Unit
        }
    )

    private fun said() = runBlocking {
        texts.of(
            Copy(work = 1, source = "phone", key = "1", format = "fb2"),
            "ru"
        ).chapters.single().sentences.single().text
    }

    private fun zip(vararg files: Pair<String, String>, names: Charset = Charsets.UTF_8) =
        File(app.cacheDir, "book.zip").also { file ->
            ZipOutputStream(file.outputStream(), names).use { zip ->
                files.forEach { (name, text) ->
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(text.toByteArray())
                }
            }
            address = file.path
        }

    @Test
    fun `an old zip names its files in letters of its own`() {
        zip("Город.fb2" to Book, names = Charset.forName("IBM866"))
        assertThat(said()).isEqualTo("Мело.")
    }

    @Test
    fun `a zipped book is read, also with something before it`() {
        zip("cover.jpg" to "a picture", "book.fb2" to Book)
        assertThat(said()).isEqualTo("Мело.")
    }

    @Test
    fun `a file that is gone is said to be gone, however Android puts it`() {
        address = "content://books/1"
        shadowOf(app.contentResolver).registerInputStreamSupplier(Uri.parse(address)) {
            throw IllegalArgumentException("Failed to determine if it is a child")
        }
        assertThrows(SourceProblem.NotFound::class.java) { said() }
        address = File(app.cacheDir, "gone.fb2").path
        assertThrows(SourceProblem.NotFound::class.java) { said() }
    }

    private companion object {
        const val Book = "<FictionBook><body><section><p>Мело.</p></section></body></FictionBook>"
    }
}
