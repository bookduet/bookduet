package org.bookduet.server

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import org.bookduet.sources.Sources

/** The last copy of what the reader made, on their own server. The server keeps it and never looks inside. */
interface ServerCopy {
    /** Sends a copy made [at], read from [open]. False when there is no server or it doesn't take it. */
    suspend fun keep(at: Long, open: () -> InputStream): Boolean

    /** When the copy there was made, and what is in it. Null when there is none. */
    suspend fun kept(): Pair<Long, ByteArray>?
}

@ContributesBinding(AppScope::class)
@Inject
class HttpServerCopy(private val sources: Sources, private val http: OkHttpClient) : ServerCopy {
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun keep(at: Long, open: () -> InputStream): Boolean =
        ask("PUT", Copied(at, open)) { true } ?: false

    override suspend fun kept(): Pair<Long, ByteArray>? {
        val text = ask("GET", null) { it } ?: return null
        return try {
            json.decodeFromString<Backup>(text).let { it.at to Base64.getDecoder().decode(it.body) }
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private suspend fun <T : Any> ask(method: String, body: RequestBody?, answer: (String) -> T): T? {
        val ours = sources.connected.first().firstNotNullOfOrNull { sources.source(it.id) as? HasAdvice } ?: return null
        val (base, headers) = ours.advice()
        val request = Request.Builder().url(base.newBuilder().addPathSegment("backup").build()).headers(headers)
            .method(method, body).build()
        return withContext(Dispatchers.IO) {
            try {
                http.newCall(request).execute().use { if (it.isSuccessful) answer(it.body.string()) else null }
            } catch (_: IOException) {
                null
            }
        }
    }

    /** A [Backup] whose body is written as it is read: a file in letters and digits, which JSON needn't escape. */
    private class Copied(private val at: Long, private val open: () -> InputStream) : RequestBody() {
        override fun contentType() = "application/json".toMediaType()

        override fun writeTo(sink: BufferedSink) {
            sink.writeUtf8("{\"at\":$at,\"body\":\"")
            // Closing the encoder writes its last letters, and would close the request with it.
            val letters = object : FilterOutputStream(sink.outputStream()) {
                override fun write(bytes: ByteArray, from: Int, count: Int) = out.write(bytes, from, count)

                override fun close() = flush()
            }
            Base64.getEncoder().wrap(letters).use { to -> open().use { it.copyTo(to) } }
            sink.writeUtf8("\"}")
        }
    }
}
