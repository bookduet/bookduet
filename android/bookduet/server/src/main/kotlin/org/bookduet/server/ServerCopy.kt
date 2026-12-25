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
import okhttp3.Response
import okio.BufferedSink
import org.bookduet.sources.Sources

/** The last copy of what the reader made, on their own server. The server keeps it and never reads it. */
interface ServerCopy {
    /**
     * Sends a copy made [at], read from [open]. [replacing] when the reader agreed that it takes the place of another
     * phone's. False when there is no server or it doesn't take it.
     */
    suspend fun keep(at: Long, replacing: Boolean, open: () -> InputStream): Boolean

    /** What is there now. Null when that can't be told: there is no server, or it gives no answer. */
    suspend fun kept(): Kept?
}

/** What a server says of its copy. */
sealed interface Kept {
    data object None : Kept

    /** [at] is when it was made, and [bytes] are what was sent; empty when they can't be read. */
    class Copy(val at: Long, val bytes: ByteArray) : Kept
}

@ContributesBinding(AppScope::class)
@Inject
class HttpServerCopy(private val sources: Sources, private val http: OkHttpClient) : ServerCopy {
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun keep(at: Long, replacing: Boolean, open: () -> InputStream): Boolean =
        ask("PUT", Copied(at, replacing, open)) { it.isSuccessful } ?: false

    override suspend fun kept(): Kept? = ask("GET", null) { answer ->
        val text = if (answer.isSuccessful) answer.body.string() else ""
        when {
            answer.code == NotFound || answer.isSuccessful && text.isEmpty() -> Kept.None
            answer.isSuccessful -> read(text)
            else -> null
        }
    }

    private fun read(text: String): Kept? = try {
        json.decodeFromString<Backup?>(text)?.let { Kept.Copy(it.at, bytesOf(it.body)) } ?: Kept.None
    } catch (_: SerializationException) {
        null
    }

    private fun bytesOf(body: String): ByteArray = try {
        Base64.getDecoder().decode(body)
    } catch (_: IllegalArgumentException) {
        ByteArray(0)
    }

    private suspend fun <T : Any> ask(method: String, body: RequestBody?, answer: (Response) -> T?): T? {
        val ours = sources.connected.first().firstNotNullOfOrNull { sources.source(it.id) as? HasAdvice } ?: return null
        val (base, headers) = ours.advice()
        val request = Request.Builder().url(base.newBuilder().addPathSegment("backup").build()).headers(headers)
            .method(method, body).build()
        return withContext(Dispatchers.IO) {
            try {
                http.newCall(request).execute().use(answer)
            } catch (_: IOException) {
                null
            }
        }
    }

    /** A [BackupSent] whose body is written as it is read: a file in letters and digits, which JSON needn't escape. */
    private class Copied(
        private val at: Long,
        private val replacing: Boolean,
        private val open: () -> InputStream
    ) : RequestBody() {
        override fun contentType() = "application/json".toMediaType()

        override fun writeTo(sink: BufferedSink) {
            sink.writeUtf8("{\"at\":$at,\"replacing\":$replacing,\"body\":\"")
            // Closing the encoder writes its last letters, and would close the request with it.
            val letters = object : FilterOutputStream(sink.outputStream()) {
                override fun write(bytes: ByteArray, from: Int, count: Int) = out.write(bytes, from, count)

                override fun close() = flush()
            }
            Base64.getEncoder().wrap(letters).use { to -> open().use { it.copyTo(to) } }
            sink.writeUtf8("\"}")
        }
    }

    private companion object {
        const val NotFound = 404
    }
}
