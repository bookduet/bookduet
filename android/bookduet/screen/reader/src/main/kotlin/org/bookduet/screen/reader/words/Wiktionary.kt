package org.bookduet.screen.reader.words

import dev.zacsweers.metro.Inject
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.bookduet.screen.reader.file.escaped

/** The free dictionary that anyone can write in. It is told the word and nothing else. */
@Inject
class Wiktionary(private val http: OkHttpClient) {

    /** The first of [forms] it knows, as a word of [language], explained in [to]. */
    suspend fun find(forms: List<String>, language: String?, to: String): Meaning? = withContext(Dispatchers.IO) {
        try {
            forms.take(
                Tries
            ).firstNotNullOfOrNull { word -> pageOf(word, to)?.let { Meaning(word, it.about(language, to), null) } }
        } catch (_: IOException) {
            null
        } catch (_: SerializationException) {
            null
        }
    }

    private fun pageOf(word: String, to: String): String? {
        val address = HttpUrl.Builder().scheme("https").host("$to.wiktionary.org").addPathSegments("w/api.php")
            .addQueryParameter("action", "query").addQueryParameter("prop", "extracts")
            .addQueryParameter("explaintext", "1").addQueryParameter("redirects", "1")
            .addQueryParameter("format", "json").addQueryParameter("formatversion", "2")
            .addQueryParameter("titles", word).build()
        val asked = Request.Builder().url(address).header("User-Agent", "BookDuet (Android)").build()
        return http.newCall(asked).execute().use { answer ->
            if (!answer.isSuccessful) throw IOException("Answered ${answer.code}")
            Lenient.decodeFromString<Answer>(answer.body.string()).query.pages.firstOrNull()?.extract
                ?.takeIf { it.isNotBlank() }
        }
    }

    /** One page has a word in every language it is a word of: the part for [language], when it can be told. */
    private fun String.about(language: String?, to: String): String {
        val name = language?.let { Locale.forLanguageTag(it).getDisplayLanguage(Locale.forLanguageTag(to)) }
        val parts = split(Regex("""(?m)^== ?(?=[^=])"""))
        val part = parts.find { name != null && it.startsWith(name, ignoreCase = true) }?.substringAfter('\n') ?: this
        return escaped(part.replace(Regex("""(?m)^=+ ?(.*?) ?=+$"""), "$1").replace(Regex("\n{2,}"), "\n").trim())
            .take(Longest).replace("\n", "<br>")
    }

    @Serializable private data class Answer(val query: Query)

    @Serializable private data class Query(val pages: List<Found> = emptyList())

    @Serializable private data class Found(val extract: String? = null)

    private companion object {
        const val Tries = 3
        const val Longest = 2500
        val Lenient = Json { ignoreUnknownKeys = true }
    }
}
