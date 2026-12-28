package org.bookduet.rating.fantlab

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.bookduet.ratings.Rated
import org.bookduet.ratings.RatingSite
import org.bookduet.ratings.Scale
import org.bookduet.ratings.SitesBook
import org.bookduet.ratings.among
import org.bookduet.ratings.searched
import org.bookduet.server.BookName
import org.bookduet.sources.FreeLibrary
import org.bookduet.sources.Web

/**
 * Science fiction and fantasy, and much of what its readers read besides; Russian and translated. An open API without
 * a key, whose answers may be used with a link to the page: https://github.com/FantLab/FantLab-API, read in December
 * 2026. It names no limit.
 */
@ContributesIntoSet(AppScope::class, binding = binding<RatingSite>())
@Inject
class FantLab(http: OkHttpClient) : RatingSite {
    override val id = "fantlab"
    override val name = "FantLab"
    override val about = R.string.fantlab_books
    override val place = 2
    override val outOf = 10
    override val scale = Scale(usual = 7.87, apart = 0.56, voters = 1.7, floor = 0.25, trust = 1.0)
    override val pause = 700.milliseconds
    private val web = Web(http, "https://api.fantlab.ru".toHttpUrl(), FreeLibrary.Asker)

    override suspend fun find(book: BookName): Rated? {
        val works = web.get<List<Work>>("search-works", "q" to book.searched, "page" to 1, "onlymatches" to 1)
        return book.among(works.filter { it.kind in Books }.map { it.toBook() })
    }

    /** Its server is written in Perl: a number may come as text, or alone in a list. */
    @Serializable
    private class Work(
        @SerialName("work_id") val id: JsonElement? = null,
        @SerialName("name_eng") val kind: String = "",
        val name: String = "",
        @SerialName("rusname") val russian: String = "",
        /** Several, with ";" between them. */
        @SerialName("altname") val others: String = "",
        @SerialName("all_autor_name") val author: String = "",
        @SerialName("all_autor_rusname") val authorInRussian: String = "",
        @SerialName("midmark_by_weight") val mark: JsonElement? = null,
        @SerialName("markcount") val marks: JsonElement? = null
    ) {
        fun toBook() = SitesBook(
            (listOf(name, russian) + others.split(';')).map { it.trim() }.filter { it.isNotEmpty() },
            listOf(author, authorInRussian).filter { it.isNotEmpty() },
            Rated(mark.number(), marks.number().toInt(), "https://fantlab.ru/work${id.number().toInt()}")
        )

        private fun JsonElement?.number(): Double =
            ((this as? JsonArray)?.firstOrNull() ?: this).let { it as? JsonPrimitive }?.contentOrNull?.toDoubleOrNull()
                ?: 0.0
    }

    private companion object {
        /** What is a book, among reviews, excerpts, films and cycles. */
        val Books = setOf(
            "novel", "story", "shortstory", "collection", "piece", "poem", "graphicnovel", "epic", "documental",
            "tale", "omnibus", "anthology"
        )
    }
}
