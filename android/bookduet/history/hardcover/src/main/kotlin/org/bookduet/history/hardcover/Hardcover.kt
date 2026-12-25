package org.bookduet.history.hardcover

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import org.bookduet.library.history.Account
import org.bookduet.library.history.FoundPast
import org.bookduet.library.history.HistoryFormat
import org.bookduet.library.history.RatedBook
import org.bookduet.library.history.dayOf
import org.bookduet.library.history.isbnOf

private const val OnePage = 100
private const val MostPages = 500

/** The reader's own shelves, through Hardcover's API with the key they signed in with. */
@ContributesIntoSet(AppScope::class, binding = binding<HistoryFormat>())
@Inject
class Hardcover(http: OkHttpClient, override val signIn: HardcoverSignIn) : HistoryFormat, Account {
    override val id = "hardcover"
    override val name = R.string.hardcover
    override val account: Account get() = this
    override val secrets = "hardcover"
    private val api = HardcoverApi(http)
    private val ratings = HardcoverRatings(api)

    override suspend fun read(token: String): List<FoundPast> {
        val books = mutableListOf<FoundPast>()
        for (page in 0 until MostPages) {
            val part = buildJsonObject {
                put("from", page * OnePage)
                put("count", OnePage)
            }
            val shelf = api.ask<Data>(token, Question, part).me.firstOrNull()?.books.orEmpty()
            books += shelf.mapNotNull { it.toFound() }
            if (shelf.size < OnePage) break
        }
        return books
    }

    override suspend fun rate(token: String, book: RatedBook) = ratings.rate(token, book)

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
