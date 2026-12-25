package org.bookduet.source.phone

import kotlinx.serialization.Serializable
import org.bookduet.sources.Facts

private const val MostName = 1_000
private const val MostAbout = 20_000
private const val MostGenres = 50

/** What a file says of itself. */
@Serializable
internal data class Info(
    val title: String? = null,
    val author: String? = null,
    val series: String? = null,
    val seriesNumber: Double? = null,
    val language: String? = null,
    val about: String? = null,
    val genres: List<String> = emptyList(),
    val pages: Int? = null,
    val year: Int? = null,
    val isbn: String? = null,
    val narrator: String? = null,
    val album: String? = null,
    val millis: Long? = null,
    val isFilm: Boolean = false
) {
    /**
     * A file can say anything at any length, and the database can't show a row of megabytes. Its language is kept as
     * that of every other source is.
     */
    fun cut() = copy(
        title = title?.take(MostName),
        author = author?.take(MostName),
        series = series?.take(MostName),
        language = Facts.language(language?.take(MostName)),
        about = about?.take(MostAbout),
        genres = genres.take(MostGenres).map { it.take(MostName) },
        narrator = narrator?.take(MostName),
        album = album?.take(MostName)
    )
}

/** With the picture still in it, as it was found. */
internal class Found(val info: Info, val picture: ByteArray? = null)
