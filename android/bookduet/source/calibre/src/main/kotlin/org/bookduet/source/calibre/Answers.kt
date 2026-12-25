package org.bookduet.source.calibre

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import org.bookduet.sources.Facts
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile

@Serializable
internal data class LibraryInfo(@SerialName("library_map") val libraries: Map<String, String>) {
    companion object {
        const val Path = "ajax/library-info"
    }
}

@Serializable
internal data class SearchAnswer(
    @SerialName("total_num") val total: Int,
    @SerialName("book_ids") val ids: List<Int>
)

@Serializable
internal data class Metadata(
    val title: String,
    val authors: List<String> = emptyList(),
    val series: String? = null,
    @SerialName("series_index") val seriesIndex: Double? = null,
    val tags: List<String> = emptyList(),
    val comments: String? = null,
    val languages: List<String> = emptyList(),
    val pubdate: String? = null,
    /** 0 while nobody counted them. */
    val pages: Int = 0,
    val identifiers: Map<String, String> = emptyMap(),
    @SerialName("last_modified") val changed: String,
    val formats: List<String> = emptyList(),
    @SerialName("format_metadata") val files: Map<String, FileFacts> = emptyMap()
) {
    @Serializable
    data class FileFacts(val size: Long? = null)

    fun asFound(key: String, cover: String) = FoundBook(
        key,
        title,
        authors.joinToString(", "),
        formats.map { FoundFile(it.lowercase(), files[it]?.size) },
        series = series,
        seriesNumber = seriesIndex.takeIf { series != null },
        language = languages.firstNotNullOfOrNull(Facts::language),
        about = Facts.plain(comments),
        genres = tags,
        pages = pages.takeIf { it > 0 },
        year = Facts.year(pubdate),
        isbn = identifiers["isbn"],
        cover = cover
    )
}

@Serializable
internal data class LastRead(
    val device: String,
    val cfi: String? = null,
    /** Seconds since 1970. */
    val epoch: Double = 0.0,
    @SerialName("pos_frac") val fraction: Double = 0.0
)

@Serializable
internal data class SentPlace(
    val device: String,
    val cfi: String,
    @SerialName("pos_frac") val fraction: Double
)

@Serializable
internal data class Annotations(
    @SerialName("annotations_map") val all: Map<String, List<Annotation>> = emptyMap()
)

/** A highlight or a bookmark, as Calibre's own reader writes them. What isn't given isn't sent. */
@Serializable
internal data class Annotation(
    val type: String,
    val timestamp: String,
    val removed: Boolean? = null,
    val uuid: String? = null,
    @SerialName("highlighted_text") val text: String? = null,
    val notes: String? = null,
    @SerialName("start_cfi") val start: String? = null,
    @SerialName("end_cfi") val end: String? = null,
    @SerialName("spine_index") val chapter: Int? = null,
    val style: JsonObject? = null,
    val title: String? = null,
    @SerialName("pos_type") val posType: String? = null,
    val pos: String? = null
)
