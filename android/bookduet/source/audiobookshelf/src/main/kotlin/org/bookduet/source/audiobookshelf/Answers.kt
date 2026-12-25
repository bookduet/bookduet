package org.bookduet.source.audiobookshelf

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.bookduet.sources.Facts
import org.bookduet.sources.Tokens
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile

internal fun String.asJson(): RequestBody = toRequestBody("application/json".toMediaType())

@Serializable
internal data class Status(val app: String)

@Serializable
internal data class SignIn(val username: String, val password: String)

@Serializable
internal data class SignedIn(val user: Me)

@Serializable
internal data class Me(
    val username: String,
    val accessToken: String? = null,
    val refreshToken: String? = null,
    /** What servers before 2.26 have instead. It doesn't run out. */
    val token: String? = null,
    val bookmarks: List<Bookmark> = emptyList()
) {
    fun tokens() = Tokens(accessToken ?: token.orEmpty(), refreshToken)
}

@Serializable
internal data class Shelves(val libraries: List<Shelf>)

@Serializable
internal data class Shelf(val id: String, val name: String, val mediaType: String = "book")

@Serializable
internal data class Items(val results: List<Item>, val total: Int)

@Serializable
internal data class Item(val id: String, val updatedAt: Long = 0, val media: Media) {

    fun asFound(cover: String): FoundBook {
        val facts = media.metadata
        val minutes = media.duration?.let { (it / Minute).toInt() }?.takeIf { it > 0 }
        val audio = FoundFile(Audio, media.size, narrator = facts.narratorName?.ifEmpty { null }, minutes = minutes)
            .takeIf { media.numTracks > 0 || media.numEpisodes > 0 }
        // Written as "Discworld #2, Tiffany Aching #1".
        val series = facts.seriesName?.substringBefore(", ")?.ifEmpty { null }
        return FoundBook(
            id,
            facts.title.orEmpty(),
            facts.authorName ?: facts.author.orEmpty(),
            listOfNotNull(media.ebookFormat?.let { FoundFile(it) }, audio),
            series = series?.substringBeforeLast(" #"),
            seriesNumber = series?.substringAfterLast(" #", "")?.toDoubleOrNull(),
            language = Facts.language(facts.language),
            about = Facts.plain(facts.description),
            genres = facts.genres,
            minutes = minutes,
            year = Facts.year(facts.publishedYear),
            isbn = facts.isbn,
            cover = cover.takeIf { media.coverPath != null }
        )
    }

    companion object {
        /** However many files it is in. The list of books doesn't say. */
        const val Audio = "audio"
        private const val Minute = 60
    }
}

@Serializable
internal data class Media(
    val metadata: ItemFacts,
    val coverPath: String? = null,
    val numTracks: Int = 0,
    val numEpisodes: Int = 0,
    val duration: Double? = null,
    val size: Long? = null,
    val ebookFormat: String? = null
)

@Serializable
internal data class ItemFacts(
    val title: String? = null,
    val authorName: String? = null,
    /** A podcast's. */
    val author: String? = null,
    val narratorName: String? = null,
    val seriesName: String? = null,
    val genres: List<String> = emptyList(),
    val publishedYear: String? = null,
    val description: String? = null,
    val isbn: String? = null,
    val language: String? = null
)

/** One item with its files. */
@Serializable
internal data class Opening(val media: Files) {
    @Serializable
    data class Files(
        val tracks: List<Track> = emptyList(),
        val chapters: List<Chapter> = emptyList(),
        val episodes: List<Episode> = emptyList()
    )

    @Serializable
    data class Track(val ino: String, val duration: Double = 0.0, val startOffset: Double = 0.0)

    @Serializable
    data class Chapter(val start: Double, val title: String)

    @Serializable
    data class Episode(val title: String? = null, val publishedAt: Long? = null, val audioFile: Track)
}

/** Times in seconds, but for [lastUpdate] and [finishedAt]: those are in milliseconds since 1970. */
@Serializable
internal data class MediaProgress(
    val duration: Double? = null,
    val progress: Double? = null,
    val currentTime: Double? = null,
    val isFinished: Boolean? = null,
    /** Usually a CFI, but a page in a PDF, which may come as a number. */
    val ebookLocation: JsonPrimitive? = null,
    val ebookProgress: Double? = null,
    val lastUpdate: Long? = null,
    val finishedAt: Long? = null
)

@Serializable
internal data class Bookmark(
    val libraryItemId: String? = null,
    val time: Double,
    val title: String,
    val createdAt: Long? = null
)

@Serializable
internal data class Sessions(val sessions: List<Session>, val deviceInfo: Device)

@Serializable
internal data class Device(val deviceId: String, val clientName: String = "BookDuet")

@Serializable
internal data class Session(
    val id: String,
    val libraryItemId: String,
    val mediaType: String = "book",
    val displayTitle: String = "",
    val displayAuthor: String = "",
    val duration: Double,
    /** Played from the phone. */
    val playMethod: Int = 3,
    val mediaPlayer: String = "BookDuet",
    val date: String,
    val dayOfWeek: String,
    val startTime: Double,
    val currentTime: Double,
    val timeListening: Long,
    val startedAt: Long,
    val updatedAt: Long
)
