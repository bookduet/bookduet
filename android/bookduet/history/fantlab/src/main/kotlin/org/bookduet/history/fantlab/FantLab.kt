package org.bookduet.history.fantlab

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.bookduet.library.history.FoundPast
import org.bookduet.library.history.HistoryFormat
import org.bookduet.library.history.ProfileSite
import org.bookduet.library.history.ProfileSite.Profile
import org.bookduet.library.history.starsOf
import org.bookduet.sources.SourceProblem

private const val Best = 10
private const val OnePage = 200
private const val MostPages = 250
private const val BetweenPages = 1_000L
private const val NotFound = 404
private val PageOfReader = Regex("fantlab\\.(?:ru|org)/user(\\d+)", RegexOption.IGNORE_CASE)

/** The ratings on a public profile, through the site's own API: github.com/FantLab/FantLab-API. It needs no key. */
@ContributesIntoSet(AppScope::class, binding = binding<HistoryFormat>())
@Inject
class FantLab(private val http: OkHttpClient) : HistoryFormat, ProfileSite {
    override val id = "fantlab"
    override val name = R.string.fantlab
    override val site: ProfileSite get() = this
    override val open = true
    override val about = R.string.fantlab_about

    override suspend fun find(name: String): Profile? {
        val id = PageOfReader.find(name)?.groupValues?.get(1) ?: idOf(name.trim()) ?: return null
        val reader = ask("user", id) ?: return null
        return Profile(id, reader.text("login") ?: return null, reader.text("markcount")?.toIntOrNull() ?: 0)
    }

    private suspend fun idOf(login: String): String? {
        val found = ask("userlogin") { addQueryParameter("usersearch", login) }
        return found?.text("user_id")?.takeIf { it != "0" }
    }

    override suspend fun read(profile: Profile, soFar: (Int) -> Unit): List<FoundPast> {
        val books = mutableListOf<FoundPast>()
        var page = 0
        do {
            page++
            if (page > 1) delay(BetweenPages)
            val answer = ask("user", profile.id, "marks") {
                addQueryParameter("page", "$page")
                addQueryParameter("sort", "date")
            }
            val marks = (answer?.get("items") as? JsonArray).orEmpty()
            books += marks.filterIsInstance<JsonObject>().mapNotNull { it.book() }
            soFar(books.size)
        } while (marks.size == OnePage && page < MostPages)
        return books
    }

    /** The day a mark was given is the only one there is, and mostly not the day the book was finished. */
    private fun JsonObject.book(): FoundPast? {
        val title = text("work_name") ?: text("work_name_orig") ?: return null
        return FoundPast(
            title = title,
            author = text("work_author") ?: text("work_author_orig").orEmpty(),
            finished = true,
            stars = starsOf(text("mark").orEmpty(), Best),
            kinds = listOfNotNull(text("work_type"))
        )
    }

    /** Numbers come as numbers or as text, and what is missing as null or as nothing. */
    private fun JsonObject.text(name: String): String? =
        (this[name] as? JsonPrimitive)?.contentOrNull?.trim()?.ifEmpty { null }

    /** Null when there is no such page. */
    private suspend fun ask(vararg path: String, with: HttpUrl.Builder.() -> Unit = {}): JsonObject? {
        val address = Api.newBuilder().apply { path.forEach(::addPathSegment) }.apply(with).build()
        return withContext(Dispatchers.IO) {
            try {
                http.newCall(Request.Builder().url(address).build()).execute().use(::read)
            } catch (problem: IOException) {
                throw SourceProblem.Unreachable(address.host, null, problem)
            }
        }
    }

    private fun read(answer: Response): JsonObject? {
        if (answer.code == NotFound) return null
        if (!answer.isSuccessful) throw SourceProblem.Broken("FantLab answered ${answer.code}")
        return try {
            Json.decodeFromString<JsonObject>(answer.body.string())
        } catch (problem: SerializationException) {
            throw SourceProblem.Broken("FantLab answered something else", problem)
        }
    }

    private companion object {
        val Api = "https://api.fantlab.ru/".toHttpUrl()
    }
}
