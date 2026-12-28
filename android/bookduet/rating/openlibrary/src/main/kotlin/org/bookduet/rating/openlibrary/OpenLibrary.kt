package org.bookduet.rating.openlibrary

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.bookduet.ratings.Rated
import org.bookduet.ratings.RatingSite
import org.bookduet.ratings.Scale
import org.bookduet.ratings.SitesBook
import org.bookduet.ratings.among
import org.bookduet.ratings.numbered
import org.bookduet.ratings.searched
import org.bookduet.server.BookName
import org.bookduet.sources.FreeLibrary
import org.bookduet.sources.Web

/**
 * The largest open catalogue of books. It lets a program that says who it is ask one question a second:
 * https://openlibrary.org/developers/api, read in December 2026.
 */
@ContributesIntoSet(AppScope::class, binding = binding<RatingSite>())
@Inject
class OpenLibrary(http: OkHttpClient) : RatingSite {
    override val id = "openlibrary"
    override val name = "Open Library"
    override val about = R.string.open_library_books
    override val place = 1
    override val outOf = 5
    override val scale = Scale(usual = 4.0, apart = 0.3, voters = 1.1, floor = 0.1, trust = 0.8)
    override val pause = 1_100.milliseconds
    private val web = Web(http, "https://openlibrary.org".toHttpUrl(), FreeLibrary.Asker)

    override suspend fun find(book: BookName): Rated? = byNumber(book) ?: book.among(search(book.searched, MostFound))

    private suspend fun byNumber(book: BookName): Rated? {
        val isbn = book.isbn ?: return null
        val rated = book.numbered(search("isbn:$isbn", 1))
        // The next question is to the same site.
        if (rated == null) delay(pause)
        return rated
    }

    private suspend fun search(words: String, most: Int): List<SitesBook> =
        web.get<Answer>("search.json", "q" to words, "limit" to most, "fields" to Fields).docs.map { it.toBook() }

    @Serializable
    private class Answer(val docs: List<Doc>)

    @Serializable
    private class Doc(
        val key: String,
        val title: String = "",
        @SerialName("author_name") val authors: List<String> = emptyList(),
        @SerialName("author_alternative_name") val spellings: List<String> = emptyList(),
        val editions: Editions? = null,
        @SerialName("ratings_average") val average: Double = 0.0,
        @SerialName("ratings_count") val ratings: Int = 0,
        @SerialName("ratings_count_4") val fours: Int = 0
    ) {
        fun toBook() = SitesBook(
            listOf(title) + editions?.docs.orEmpty().map { it.title },
            authors + spellings,
            Rated(average, if (isOfBurst) 0 else ratings, "https://openlibrary.org$key")
        )

        /**
         * In the summer of 2026 somebody gave four stars to hundreds of thousands of books, two of every five ratings
         * there are. Nobody else rated most of them, so one or two ratings that are all four stars say nothing.
         */
        private val isOfBurst get() = ratings <= 2 && ratings == fours
    }

    /** The one of its editions that fits the search best, such as a translation. */
    @Serializable
    private class Editions(val docs: List<Edition> = emptyList())

    @Serializable
    private class Edition(val title: String = "")

    private companion object {
        const val MostFound = 10
        const val Fields = "key,title,author_name,author_alternative_name,editions,editions.title," +
            "ratings_average,ratings_count,ratings_count_4"
    }
}
