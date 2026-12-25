package org.bookduet.library.history

import com.google.common.truth.Truth.assertThat
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertThrows
import org.junit.Test

class FilesTest {

    private fun zip(vararg files: Pair<String, ByteArray>) = ByteArrayOutputStream().also { bytes ->
        ZipOutputStream(bytes).use { zip ->
            files.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content)
            }
        }
    }.toByteArray()

    private fun seen(bytes: ByteArray, name: String = "a.zip") = buildMap {
        HistoryFile(name) { bytes.inputStream() }.eachFile { path, content -> put(path, content.reader().readText()) }
    }

    @Test
    fun `every file is shown, also in a zip in the zip`() {
        val inner = zip("Книга.csv" to "x".toByteArray())
        assertThat(seen(zip("Kindle/a.csv" to "1".toByteArray(), "in.zip" to inner, "b.csv" to "2".toByteArray())))
            .containsExactly("a.zip/Kindle/a.csv", "1", "a.zip/in.zip/Книга.csv", "x", "a.zip/b.csv", "2")
        assertThat(seen("text".toByteArray(), "a.csv")).containsExactly("a.csv", "text")
    }

    @Test
    fun `a file nobody reads to the end doesn't spoil the next`() {
        val names = mutableListOf<String>()
        HistoryFile("a") { zip("1" to ByteArray(100_000), "2" to ByteArray(9)).inputStream() }
            .eachFile { path, _ -> names += path }
        assertThat(names).containsExactly("a/1", "a/2")
    }

    @Test
    fun `a bomb is left alone`() {
        val zeros = object : InputStream() {
            override fun read() = 0
            override fun read(into: ByteArray, from: Int, most: Int) = most
        }
        val budget = Budget(bytes = 1_000_000)
        assertThrows(HistoryProblem.TooLarge::class.java) { budget.over(zeros).readAllBytes() }
        val many = Budget(files = 3)
        repeat(3) { many.file() }
        assertThrows(HistoryProblem.TooLarge::class.java) { many.file() }
    }

    @Test
    fun `half a download is damaged`() {
        val whole = zip("a.csv" to ByteArray(100_000) { (it * 31 % 251).toByte() })
        assertThrows(HistoryProblem.Damaged::class.java) { seen(whole.copyOf(whole.size / 2)) }
    }
}
