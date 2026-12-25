package org.bookduet.screen.reader.page

import android.content.res.AssetManager
import android.net.Uri
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.security.SecureRandom
import java.util.Base64
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** Belongs to nobody on the network: Android keeps it for what an app shows by itself. */
internal const val PageHost = "appassets.androidplatform.net"
internal const val PageOrigin = "https://$PageHost"
internal const val PageAddress = "$PageOrigin/reader/index.html"

/** What the page makes for itself in memory: the chapters of the book as the engine prepares them. */
private val InPage = setOf("blob", "data")

/**
 * Answers every request of the page, so that nothing is left to the network: the page itself and its fonts from the
 * app, and the book under an address only this page knows. Whatever else a book asks for is refused.
 */
internal class PageServer(private val assets: AssetManager, private val fonts: OwnFonts) {
    @Volatile private var book: Served? = null

    private class Served(val token: String, val files: BookFiles) {
        val index: ByteArray by lazy {
            buildJsonObject {
                putJsonObject("entries") { files.entries.orEmpty().forEach { (name, size) -> put(name, size) } }
            }.toString().toByteArray()
        }
    }

    fun serve(files: BookFiles): String {
        val token = ByteArray(TokenBytes).also(SecureRandom()::nextBytes)
        val served = Served(Base64.getUrlEncoder().withoutPadding().encodeToString(token), files)
        book = served
        return "/book/${served.token}/"
    }

    fun stop() {
        book = null
    }

    /** Null leaves the request to the web view: only for what never leaves it. */
    fun answer(address: Uri, method: String): WebResourceResponse? = when {
        address.scheme in InPage -> null
        method != "GET" || !isOurs(address) -> empty(HttpURLConnection.HTTP_FORBIDDEN, "Forbidden")
        else -> found(address.path.orEmpty().removePrefix("/"))
            ?: empty(HttpURLConnection.HTTP_NOT_FOUND, "Not Found")
    }

    private fun found(path: String): WebResourceResponse? {
        val rest = path.substringAfter('/', "")
        return when (path.substringBefore('/')) {
            "reader" -> page(rest)
            "fonts" -> if (isPlain(rest)) font(rest)?.let { answer(typeOf(rest), it) } else null
            "book" -> book?.takeIf { it.token == rest.substringBefore('/') }
                ?.let { entry(it, rest.substringAfter('/', "")) }
            else -> null
        }
    }

    private fun page(path: String): WebResourceResponse? = when {
        !isPlain(path) -> null
        path == "duet.js" -> asset("duet/duet.js")
        // Lirelle's page stays as it is: ours joins it here.
        path == "index.html" -> asset("reader/$path")?.use { it.readBytes().decodeToString() }
            ?.replace("</body>", "<script type=\"module\" src=\"duet.js\"></script></body>")
            ?.byteInputStream()
        else -> asset("reader/$path")
    }?.let { answer(typeOf(path), it) }

    private fun font(path: String) =
        if (path.startsWith(Own)) fonts.open(path.removePrefix(Own)) else asset("fonts/$path")

    private fun entry(served: Served, name: String): WebResourceResponse? {
        val files = served.files
        return if (files.entries != null && name == "index.json") {
            answer("application/json", ByteArrayInputStream(served.index))
        } else {
            try {
                files.open(name)?.let { answer(typeOf(name).takeUnless { it == Script } ?: Bytes, it) }
            } catch (_: IOException) {
                null
            } catch (_: IllegalStateException) {
                // The book was closed while the page was still asking.
                null
            }
        }
    }

    private fun asset(path: String): InputStream? = try {
        assets.open(path)
    } catch (_: IOException) {
        null
    }

    companion object {
        const val Own = "own/"
        private const val TokenBytes = 24
    }
}

/** Whether [address] is ours, and nothing that only looks like it. */
internal fun isOurs(address: Uri): Boolean =
    address.scheme == "https" && address.host == PageHost && address.port == -1 && address.userInfo == null

/** Whether [path] is a plain way down, that leads nowhere else. */
internal fun isPlain(path: String): Boolean = path.isNotEmpty() && '\\' !in path && '\u0000' !in path &&
    path.split('/').none { it.isEmpty() || it == "." || it == ".." }

private fun answer(type: String, data: InputStream) = WebResourceResponse(
    type,
    if (type.startsWith("text/") || type == "application/json") "utf-8" else null,
    HttpURLConnection.HTTP_OK,
    "OK",
    Guards,
    data
)

private fun empty(status: Int, reason: String) =
    WebResourceResponse("text/plain", "utf-8", status, reason, Guards, ByteArrayInputStream(ByteArray(0)))

/** Only our own scripts run, and nothing is loaded from elsewhere, whatever a book says. */
private val Guards = mapOf(
    "Content-Security-Policy" to "default-src 'none'; script-src 'self'; style-src 'self' blob: 'unsafe-inline'; " +
        "img-src 'self' blob: data:; font-src 'self' blob: data:; media-src blob:; connect-src 'self'; " +
        "frame-src blob:; object-src 'none'; base-uri 'none'; form-action 'none'",
    "X-Content-Type-Options" to "nosniff",
    "Cache-Control" to "no-store"
)

/** A script in a book is served as [Bytes]: it couldn't run even if everything else failed. */
private const val Script = "text/javascript"
private const val Bytes = "application/octet-stream"

private val Types = mapOf(
    "html" to "text/html",
    "js" to Script,
    "css" to "text/css",
    "xhtml" to "application/xhtml+xml",
    "opf" to "application/oebps-package+xml",
    "xml" to "application/xml",
    "svg" to "image/svg+xml",
    "png" to "image/png",
    "jpg" to "image/jpeg",
    "jpeg" to "image/jpeg",
    "gif" to "image/gif",
    "webp" to "image/webp",
    "ttf" to "font/ttf",
    "otf" to "font/otf",
    "woff" to "font/woff",
    "woff2" to "font/woff2"
)

private fun typeOf(path: String) = Types[path.substringAfterLast('.').lowercase()] ?: Bytes
