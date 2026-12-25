package org.bookduet.source.kavita

import kotlin.math.abs
import kotlinx.serialization.Serializable
import org.bookduet.sources.Facts
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile

@Serializable
internal data class SignIn(val username: String, val password: String, val apiKey: String = "")

@Serializable
internal data class Me(val username: String, val apiKey: String? = null)

@Serializable
internal data class Shelf(val id: Int, val name: String)

/** All series, in the order in which they were added: a new one doesn't move the others to another page. */
@Serializable
internal data class SeriesAsked(
    val id: Int = 0,
    val name: String = "",
    val statements: List<Statement> = emptyList(),
    val combination: Int = 1,
    val sortOptions: Order = Order(),
    val limitTo: Int = 0
) {
    @Serializable
    data class Order(val sortField: Int = Created, val isAscending: Boolean = true)

    @Serializable
    data class Statement(val comparison: Int = Equal, val field: Int = Library, val value: String)

    companion object {
        private const val Created = 2
        private const val Equal = 0
        private const val Library = 19

        fun of(library: Int) = SeriesAsked(statements = listOf(Statement(value = "$library")))
    }
}

/** The header that says how many there are. */
@Serializable
internal data class Pagination(val totalItems: Int)

@Serializable
internal data class Series(val id: Int, val name: String)

@Serializable
internal data class SeriesDetail(
    val volumes: List<Volume> = emptyList(),
    val chapters: List<Chapter> = emptyList(),
    val specials: List<Chapter> = emptyList(),
    val storylineChapters: List<Chapter> = emptyList()
) {
    fun asFound(series: Series, cover: (Chapter) -> String): List<FoundBook> {
        // A chapter can be in several of the lists.
        val all = volumes.flatMap { volume -> volume.chapters.map { it to volume } } +
            (chapters + specials + storylineChapters).map { it to null }
        val once = all.distinctBy { (chapter, _) -> chapter.id }
        return once.map { (chapter, volume) -> chapter.asFound(series, volume, once.size == 1, cover(chapter)) }
    }
}

@Serializable
internal data class Volume(
    val name: String = "",
    val minNumber: Double = 0.0,
    val chapters: List<Chapter> = emptyList()
)

@Serializable
internal data class Named(val title: String)

@Serializable
internal data class Person(val name: String)

/** What Kavita calls a chapter is a file, or several: a book, an issue or a chapter of a comic. */
@Serializable
internal data class Chapter(
    val id: Int,
    val title: String = "",
    val titleName: String? = null,
    val minNumber: Double = 0.0,
    val pages: Int = 0,
    val files: List<File> = emptyList(),
    val summary: String? = null,
    val language: String? = null,
    val releaseDate: String? = null,
    val isbn: String? = null,
    val writers: List<Person> = emptyList(),
    val genres: List<Named> = emptyList()
) {
    @Serializable
    data class File(val bytes: Long? = null, val extension: String? = null)

    fun asFound(series: Series, volume: Volume?, alone: Boolean, cover: String): FoundBook {
        val number = listOfNotNull(minNumber, volume?.minNumber).find { abs(it) < NoNumber }
        val inSeries = listOfNotNull(
            series.name,
            volume?.name?.takeIf { abs(volume.minNumber) < NoNumber },
            title.takeIf { abs(minNumber) < NoNumber }
        ).joinToString(", ")
        val format = files.firstOrNull()?.extension?.removePrefix(".")?.lowercase().orEmpty()
        return FoundBook(
            "$id",
            titleName?.ifEmpty { null } ?: if (alone) series.name else inSeries,
            writers.joinToString(", ") { it.name },
            // Several files come as one archive of all their pages.
            listOf(
                FoundFile(
                    if (files.size >
                        1
                    ) "cbz" else format,
                    files.mapNotNull { it.bytes }.sum(),
                    pages = pages
                )
            ),
            series = series.name.takeUnless { alone },
            seriesNumber = number.takeUnless { alone },
            language = Facts.language(language),
            about = Facts.plain(summary),
            genres = genres.map { it.title },
            pages = pages.takeIf { it > 0 },
            year = Facts.year(releaseDate),
            isbn = isbn?.ifEmpty { null },
            cover = cover
        )
    }
}

/** Kavita writes ±100000 for a volume or a chapter that has no number. */
private const val NoNumber = 100_000

@Serializable
internal data class ChapterInfo(
    val seriesId: Int,
    val volumeId: Int,
    val libraryId: Int,
    val pages: Int,
    /** 3 for an EPUB. */
    val seriesFormat: Int = 0
)

/** [pageNum] is from 0. All of it has to be sent. */
@Serializable
internal data class Progress(
    val volumeId: Int = 0,
    val chapterId: Int = 0,
    val pageNum: Int = 0,
    val seriesId: Int = 0,
    val libraryId: Int = 0,
    val bookScrollId: String? = null,
    val lastModifiedUtc: String? = null
)
