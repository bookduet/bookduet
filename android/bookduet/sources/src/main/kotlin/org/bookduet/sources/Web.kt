package org.bookduet.sources

import java.io.IOException
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Headers
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/**
 * One server, asked in JSON. Everything that can go wrong comes out as a [SourceProblem]. Without a [login] nothing is
 * signed, whatever is connected at this address: that is how one signs in, and gets new tokens for old ones. The login
 * is only for this server: a catalogue may link to any other.
 */
class Web(private val http: OkHttpClient, val base: HttpUrl, val login: Login? = null) {

    /** What a server said, whatever [code] it came with, and the address it said it [from] in the end. */
    class Answer(val code: Int, val headers: Headers, val text: String, val from: HttpUrl)

    suspend inline fun <reified T> get(path: String, vararg query: Pair<String, Any?>): T =
        read(ask("GET", path, null, *query))

    suspend inline fun <reified A, reified T> post(path: String, body: A, vararg query: Pair<String, Any?>): T =
        read(ask("POST", path, Json.encodeToString(body), *query))

    /** Sends [body] and needs no more than that it was taken. */
    suspend inline fun <reified A> send(method: String, path: String, body: A, vararg query: Pair<String, Any?>) {
        good(ask(method, path, Json.encodeToString(body), *query))
    }

    /** A null in [query] isn't sent. */
    suspend fun ask(method: String, path: String, json: String? = null, vararg query: Pair<String, Any?>): Answer =
        ask(address(path, *query)) { method(method, json?.toRequestBody(JsonType) ?: emptyBody(method)) }

    suspend fun ask(address: HttpUrl, build: Request.Builder.() -> Unit = {}): Answer =
        ask(address, build) { Answer(it.code, it.headers, it.body.string(), it.request.url) }

    /** What comes for [json] when that is no text, such as sound. */
    suspend fun bytes(path: String, json: String): ByteArray =
        ask(address(path), { post(json.toRequestBody(JsonType)) }) {
            good(Answer(it.code, it.headers, "", it.request.url))
            it.body.bytes()
        }

    /** For an answer that is no text, or too long to keep in memory: [read] it while it comes. */
    suspend fun <T> ask(address: HttpUrl, build: Request.Builder.() -> Unit, read: (Response) -> T): T {
        val request = Request.Builder().url(address).header("Accept", "application/json, */*;q=0.5").apply(build)
        request.tag(Login::class.java, login?.takeIf { address.isWith(base) } ?: NoLogin)
        try {
            return http.newCall(request.build()).answer(read)
        } catch (problem: IOException) {
            throw problem.asProblem(address)
        }
    }

    fun address(path: String, vararg query: Pair<String, Any?>): HttpUrl = base.at(path).newBuilder().apply {
        query.forEach { (name, value) -> if (value != null) addQueryParameter(name, value.toString()) }
    }.build()

    /** The text of a [good] answer, as [T]. */
    inline fun <reified T> read(answer: Answer): T = try {
        Json.decodeFromString(good(answer).text)
    } catch (problem: SerializationException) {
        // A page for a browser, or another server's JSON.
        throw SourceProblem.OtherServer(null, problem)
    }

    fun good(answer: Answer): Answer = when (answer.code) {
        in Good -> answer
        WrongLogin -> throw SourceProblem.WrongLogin()
        NotFound -> throw SourceProblem.NotFound()
        // What stands before the server is there, the server itself isn't.
        in Down -> throw SourceProblem.Unreachable(base.host, base.port)
        else -> throw SourceProblem.Broken("Answered ${answer.code}", code = answer.code)
    }

    companion object {
        val Json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            explicitNulls = false
            encodeDefaults = true
        }
        private val JsonType = "application/json".toMediaType()
        private val Good = 200..299
        private const val WrongLogin = 401
        private const val NotFound = 404
        private val Down = 502..504
    }
}

private fun emptyBody(method: String): RequestBody? = if (method == "GET") null else ByteArray(0).toRequestBody()

internal fun IOException.asProblem(address: HttpUrl): SourceProblem =
    if (this is UntrustedServer) SourceProblem.Untrusted(address.host, certificate)
    else SourceProblem.Unreachable(address.host, address.port, this)

/**
 * What is asked with this in its context is asked in the middle of another request, which waits for it. It can't wait
 * for its turn like others: those who wait for it may have taken every turn there is.
 */
internal object InRequest : CoroutineContext.Element, CoroutineContext.Key<InRequest> {
    override val key get() = this
}

/**
 * What [read] makes of the answer. Whoever asks is kept away from the connection: Android ends an app whose screens
 * touch one, and even to close it may write to it.
 */
suspend fun <T> Call.answer(read: (Response) -> T): T = withContext(Dispatchers.IO) { answer().use(read) }

/** The answer, without a thread waiting for it. Leaving the screen ends the call. */
private suspend fun Call.answer(): Response = if (currentCoroutineContext()[InRequest] != null) {
    execute()
} else {
    suspendCancellableCoroutine { waiting ->
        waiting.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = waiting.resumeWithException(e)

            override fun onResponse(call: Call, response: Response) =
                waiting.resume(response) { _, unwanted, _ -> unwanted.close() }
        })
    }
}
