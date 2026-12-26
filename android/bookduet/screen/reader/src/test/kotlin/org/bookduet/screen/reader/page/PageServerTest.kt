package org.bookduet.screen.reader.page

import android.content.Context
import android.webkit.WebResourceResponse
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.io.InputStream
import org.bookduet.file.BookFiles
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PageServerTest {

    private val own = object : OwnFonts {
        override fun open(file: String): InputStream? = "font".byteInputStream().takeIf { file == "mine.ttf" }
    }
    private val server = PageServer(ApplicationProvider.getApplicationContext<Context>().assets, own)

    private class Book(private val files: Map<String, String>) : BookFiles {
        override val format = BookFiles.Format.Epub
        override val entries = files.mapValues { it.value.length.toLong() }

        override fun open(entry: String) = files[entry]?.byteInputStream()

        override fun close() = Unit
    }

    private fun ask(address: String, method: String = "GET"): WebResourceResponse? =
        server.answer(address.toUri(), method)

    private val WebResourceResponse.text get() = data.use { it.readBytes().decodeToString() }

    @Test
    fun `nothing is left to the network`() {
        listOf(
            "https://hostile.example/a.png",
            "http://appassets.androidplatform.net/reader/index.html",
            "https://appassets.androidplatform.net:8443/reader/index.html",
            "https://a@appassets.androidplatform.net/reader/index.html",
            "https://appassets.androidplatform.net.hostile.example/reader/index.html",
            "file:///data/data/org.bookduet/databases/duet",
            "content://settings/system"
        ).forEach { assertThat(ask(it)?.statusCode).isEqualTo(403) }
        assertThat(ask("$PageOrigin/reader/index.html", "POST")?.statusCode).isEqualTo(403)
    }

    @Test
    fun `the page is Lirelle's with our script in it, and runs no other`() {
        val page = checkNotNull(ask(PageAddress))
        assertThat(page.text).contains("""src="duet.js"""")
        val rules = page.responseHeaders.getValue("Content-Security-Policy")
        assertThat(rules).contains("default-src 'none'")
        assertThat(rules).contains("script-src 'self';")
        assertThat(ask("$PageOrigin/reader/duet.js")?.mimeType).isEqualTo("text/javascript")
        assertThat(ask("$PageOrigin/reader/reader.js")?.statusCode).isEqualTo(200)
    }

    @Test
    fun `a book is there only under its secret address, and none of it is a script`() {
        val base = server.serve(Book(mapOf("a.js" to "steal()", "one.xhtml" to "<html/>")))
        assertThat(ask("$PageOrigin${base}one.xhtml")?.text).isEqualTo("<html/>")
        assertThat(ask("$PageOrigin${base}a.js")?.mimeType).isEqualTo("application/octet-stream")
        assertThat(ask("$PageOrigin${base}index.json")?.text).isEqualTo("""{"entries":{"a.js":7,"one.xhtml":7}}""")
        assertThat(ask("$PageOrigin/book/guess/one.xhtml")?.statusCode).isEqualTo(404)
        val next = server.serve(Book(emptyMap()))
        assertThat(next).isNotEqualTo(base)
        assertThat(ask("$PageOrigin${base}one.xhtml")?.statusCode).isEqualTo(404)
    }

    @Test
    fun `fonts are ours or the reader's, and no way leads out of their folder`() {
        assertThat(ask("$PageOrigin/fonts/Literata-Regular.ttf")?.mimeType).isEqualTo("font/ttf")
        assertThat(ask("$PageOrigin/fonts/own/mine.ttf")?.text).isEqualTo("font")
        assertThat(ask("$PageOrigin/fonts/%2e%2e/duet/duet.js")?.statusCode).isEqualTo(404)
        assertThat(ask("$PageOrigin/reader/%2e%2e/fonts/Literata-Regular.ttf")?.statusCode).isEqualTo(404)
    }
}
