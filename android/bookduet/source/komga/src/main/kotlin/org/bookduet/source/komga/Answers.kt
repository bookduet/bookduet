package org.bookduet.source.komga

import kotlinx.serialization.Serializable
import org.bookduet.sources.Facts
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile

@Serializable
internal data class Me(val email: String)

@Serializable
internal data class Shelf(val id: String, val name: String)

@Serializable
internal data class Listed<T>(val content: List<T>, val totalElements: Int)

@Serializable
internal data class Series(val id: String, val booksCount: Int = 0, val metadata: SeriesFacts = SeriesFacts())

@Serializable
internal data class SeriesFacts(
    val title: String? = null,
    val language: String? = null,
    val genres: List<String> = emptyList()
)

@Serializable
internal data class Book(
    val id: String,
    val seriesId: String,
    val name: String,
    /** Its path on the server, or for some users its name alone. */
    val url: String,
    val sizeBytes: Long? = null,
    val media: Media,
    val metadata: BookFacts = BookFacts(),
    val readProgress: ReadProgress? = null
) {
    @Serializable
    data class Media(val pagesCount: Int = 0)

    @Serializable
    data class BookFacts(
        val title: String? = null,
        val summary: String? = null,
        val numberSort: Double? = null,
        val releaseDate: String? = null,
        val authors: List<Author> = emptyList(),
        val tags: List<String> = emptyList(),
        val isbn: String? = null
    )

    @Serializable
    data class Author(val name: String, val role: String)

    @Serializable
    data class ReadProgress(
        val page: Int,
        val completed: Boolean = false,
        val readDate: String? = null,
        val deviceName: String? = null
    )

    val format get() = url.substringAfterLast('.', "").lowercase()

    fun asFound(series: Series?, cover: String): FoundBook {
        val writers = metadata.authors.filter { it.role == "writer" }.ifEmpty { metadata.authors }
        // Komga puts every book in a series, also one that stands alone.
        val several = series?.takeIf { it.booksCount > 1 }
        val pages = media.pagesCount.takeIf { it > 0 }
        return FoundBook(
            id,
            metadata.title?.ifEmpty { null } ?: name,
            writers.map { it.name }.distinct().joinToString(", "),
            listOf(FoundFile(format, sizeBytes, pages = pages)),
            series = several?.metadata?.title,
            seriesNumber = several?.let { metadata.numberSort },
            language = Facts.language(series?.metadata?.language),
            about = metadata.summary?.ifEmpty { null },
            genres = (metadata.tags + series?.metadata?.genres.orEmpty()).distinct(),
            pages = pages,
            year = Facts.year(metadata.releaseDate),
            isbn = metadata.isbn?.ifEmpty { null },
            cover = cover
        )
    }
}

/** A place in a book with chapters, as Readium writes it. */
@Serializable
internal data class Progression(val modified: String, val device: Device, val locator: Locator)

@Serializable
internal data class Device(val id: String, val name: String)

@Serializable
internal data class Locator(val href: String? = null, val type: String? = null, val locations: Locations? = null)

@Serializable
internal data class Locations(
    val progression: Double? = null,
    val position: Int? = null,
    val totalProgression: Double? = null
)

@Serializable
internal data class Positions(val positions: List<Locator>)

@Serializable
internal data class PageRead(val page: Int? = null, val completed: Boolean)
