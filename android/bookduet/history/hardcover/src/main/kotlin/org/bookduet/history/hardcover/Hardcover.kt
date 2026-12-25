package org.bookduet.history.hardcover

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.bookduet.library.history.Account
import org.bookduet.library.history.FoundPast
import org.bookduet.library.history.HistoryFormat
import org.bookduet.library.history.dayOf
import org.bookduet.library.history.isbnOf
import org.bookduet.sources.SourceProblem

private const val Address = "https://api.hardcover.app/v1/graphql"
private const val OnePage = 100
private const val MostPages = 500
private const val Unauthorized = 401
private const val Forbidden = 403
private const val TooMany = 429
private const val MostWaitSeconds = 60L
private const val SecondMillis = 1_000L

/** The reader's own shelves, through Hardcover's API with the key they signed in with. */
@ContributesIntoSet(AppScope::class, binding = binding<HistoryFormat>())
@Inject
class Hardcover(private val http: OkHttpClient) : HistoryFormat, Account {
    override val id = "hardcover"
    override val name = R.string.hardcover
    override val account: Account get() = this
    override val secrets = "hardcover"
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun read(token: String): List<FoundPast> {
        val books = mutableListOf<FoundPast>()
        for (page in 0 until MostPages) {
            val answer = ask(token, page * OnePage).data
                ?: throw SourceProblem.Broken("Hardcover didn't understand the question")
            val shelf = answer.me.firstOrNull()?.books.orEmpty()
            books += shelf.mapNotNull { it.toFound() }
            if (shelf.size < OnePage) break
        }
        return books
    }

    /** Once more after a pause when the last minute had too many questions. */
    private suspend fun ask(token: String, from: Int): Answer = try {
        once(token, from)
    } catch (busy: Busy) {
        delay(busy.seconds.coerceIn(1, MostWaitSeconds) * SecondMillis)
        try {
            once(token, from)
        } catch (still: Busy) {
            throw SourceProblem.Broken("Hardcover is busy", still)
        }
    }

    private class Busy(val seconds: Long) : Exception()

    private suspend fun once(token: String, from: Int): Answer = withContext(Dispatchers.IO) {
        try {
            http.newCall(request(token, from)).execute().use { answer ->
                when (answer.code) {
                    Unauthorized, Forbidden -> throw SourceProblem.WrongLogin()
                    TooMany -> throw Busy(answer.header("Retry-After")?.toLongOrNull() ?: MostWaitSeconds)
                    else -> json.decodeFromString<Answer>(answer.body.string())
                }
            }
        } catch (problem: IOException) {
            throw SourceProblem.Unreachable("hardcover.app", null, problem)
        } catch (problem: SerializationException) {
            throw SourceProblem.Broken("Hardcover answered something else", problem)
        }
    }

    private fun request(token: String, from: Int): Request {
        val body = buildJsonObject {
            put("query", Question)
            putJsonObject("variables") {
                put("from", from)
                put("count", OnePage)
            }
        }
        // The site gives the key with or without the word before it.
        return Request.Builder().url(Address).header("Authorization", "Bearer ${token.removePrefix("Bearer ").trim()}")
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
    }

    @Serializable
    private class Answer(val data: Data? = null)

    @Serializable
    private class Data(val me: List<Me> = emptyList())

    @Serializable
    private class Me(@SerialName("user_books") val books: List<Shelved> = emptyList())

    @Serializable
    private class Shelved(
        @SerialName("status_id") val status: Int = 0,
        val rating: Double? = null,
        @SerialName("first_started_reading_date") val started: String? = null,
        @SerialName("last_read_date") val read: String? = null,
        val book: Book? = null,
        val edition: Edition? = null
    )

    @Serializable
    private class Book(val title: String? = null, @SerialName("cached_contributors") val by: JsonElement? = null)

    @Serializable
    private class Edition(
        @SerialName("isbn_13") val long: String? = null,
        @SerialName("isbn_10") val short: String? = null
    )

    private fun Shelved.toFound(): FoundPast? {
        val title = book?.title?.ifBlank { null }
        if (title == null || status == Ignored) return null
        val finishedOn = read?.let { dayOf(it) }?.takeIf { status == Read }
        return FoundPast(
            title = title,
            author = book.by.firstAuthor(),
            isbn = edition?.let { isbnOf(it.long.orEmpty()) ?: isbnOf(it.short.orEmpty()) },
            startedOn = started?.let { dayOf(it) },
            finishedOn = finishedOn,
            finished = status == Read,
            opened = status != Wanted,
            stars = rating?.takeIf { it > 0 }
        )
    }

    /** [{"author": {"name": "..."}, "contribution": null}]: translators and narrators have a contribution. */
    private fun JsonElement?.firstAuthor(): String {
        val all = (this as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
        val first = all.find { (it["contribution"] as? JsonPrimitive)?.contentOrNull in setOf(null, "", "Author") }
        val author = (first ?: all.firstOrNull())?.get("author") as? JsonObject
        return (author?.get("name") as? JsonPrimitive)?.contentOrNull.orEmpty()
    }

    private companion object {
        const val Wanted = 1
        const val Read = 3
        const val Ignored = 6
        const val Question = "query Shelves(${'$'}from: Int!, ${'$'}count: Int!) { me { user_books(" +
            "offset: ${'$'}from, limit: ${'$'}count, order_by: {id: asc}) { status_id rating " +
            "first_started_reading_date last_read_date book { title cached_contributors } " +
            "edition { isbn_10 isbn_13 } } } }"
    }
}
