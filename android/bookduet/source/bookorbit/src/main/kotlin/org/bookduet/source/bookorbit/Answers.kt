package org.bookduet.source.bookorbit

import kotlinx.serialization.Serializable
import org.bookduet.sources.Facts
import org.bookduet.sources.Tokens
import org.bookduet.store.AudioFormats
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile

@Serializable
internal data class Identity(val product: String)

@Serializable
internal data class SignIn(
    val username: String,
    val password: String,
    val clientKind: String = App,
    val deviceLabel: String = "BookDuet"
)

@Serializable
internal data class SignedIn(val accessToken: String, val refreshToken: String? = null, val user: Person) {
    fun tokens() = Tokens(accessToken, refreshToken)
}

@Serializable
internal data class Person(val username: String)

@Serializable
internal data class Refresh(val refreshToken: String)

@Serializable
internal data class Renewed(val accessToken: String, val refreshToken: String? = null)

@Serializable
internal data class LoginOptions(val oidcProviders: List<Provider> = emptyList())

@Serializable
internal data class Provider(
    val slug: String,
    val clientId: String,
    val scopes: String = "openid profile email",
    val enabled: Boolean = true
)

@Serializable
internal data class OidcState(val state: String, val authorizationEndpoint: String)

@Serializable
internal data class OidcBack(
    val code: String,
    val codeVerifier: String,
    val redirectUri: String,
    val nonce: String,
    val state: String,
    val clientKind: String = App,
    val deviceLabel: String = "BookDuet"
)

/** What the server calls an app, so that it gives it a login that lasts. */
private const val App = "native"

@Serializable
internal data class Shelf(val id: Int, val name: String, val bookCount: Int = 0)

@Serializable
internal data class Query(val sort: List<Sort>, val pagination: Pagination) {
    @Serializable
    data class Sort(val field: String, val dir: String)

    @Serializable
    data class Pagination(val page: Int, val size: Int)
}

@Serializable
internal data class Cards(val items: List<Card>, val total: Int)

/** A book as in a list. Its description and its length are only in its [Detail]. */
@Serializable
internal data class Card(
    val id: Int,
    val title: String? = null,
    val authors: List<String> = emptyList(),
    val seriesName: String? = null,
    val seriesIndex: String? = null,
    val files: List<BookFile> = emptyList(),
    val publishedYear: Int? = null,
    val language: String? = null,
    val genres: List<String> = emptyList(),
    val pageCount: Int? = null,
    val isbn13: String? = null,
    val narrators: List<String> = emptyList(),
    val updatedAt: String,
    val hasCover: Boolean = false,
    val coverVersion: String? = null
) {
    val isAudio get() = files.any { it.isAudio }

    fun asFound(cover: String, detail: Detail?): FoundBook {
        val minutes = detail?.audioMetadata?.durationSeconds?.let { (it / Minute).toInt() }?.takeIf { it > 0 }
        val (audio, texts) = files.partition { it.isAudio }
        // An audiobook in many files is one thing to listen to.
        val recording = audio.firstOrNull()?.let { first ->
            val bytes = audio.sumOf { it.sizeBytes ?: 0 }.takeIf { it > 0 }
            FoundFile(first.format, bytes, narrators.joinToString(", ").ifEmpty { null }, minutes)
        }
        return FoundBook(
            "$id",
            title.orEmpty(),
            authors.joinToString(", "),
            texts.distinctBy { it.format }.map { FoundFile(it.format, it.sizeBytes) } + listOfNotNull(recording),
            series = seriesName,
            seriesNumber = seriesIndex?.toDoubleOrNull(),
            language = Facts.language(language),
            about = Facts.plain(detail?.description),
            genres = genres,
            pages = pageCount,
            minutes = minutes,
            year = publishedYear,
            isbn = isbn13,
            cover = cover.takeIf { hasCover }
        )
    }

    companion object {
        private const val Minute = 60
    }
}

@Serializable
internal data class BookFile(val id: Int, val format: String, val sizeBytes: Long? = null) {
    val isAudio get() = format in AudioFormats
}

@Serializable
internal data class Detail(
    val description: String? = null,
    val files: List<BookFile> = emptyList(),
    val audioMetadata: AudioFacts? = null,
    val readStatus: Status? = null
) {
    /** Which day the reader finished it, at midnight, and when they said so. */
    @Serializable
    data class Status(val status: String, val finishedAt: String? = null, val updatedAt: String? = null)

    @Serializable
    data class AudioFacts(val durationSeconds: Double? = null)

    /** The file that [at], a place in a text, is in: a CFI is in one with chapters, anything else in one with pages. */
    fun text(at: String): BookFile? {
        val texts = files.filterNot { it.isAudio }
        return texts.find { (it.format in Paged) != isCfi(at) } ?: texts.firstOrNull()
    }

    companion object {
        private val Paged = setOf("pdf", "cbz", "cbr", "cb7", "cbt", "djvu")
    }
}

internal fun isCfi(at: String) = at.startsWith("epubcfi(")

@Serializable
internal data class Manifest(
    val revision: String,
    val assets: List<Asset>,
    val chapters: List<Chapter> = emptyList(),
    val totalDurationMs: Long = 0
) {
    @Serializable
    data class Asset(val assetId: String, val durationMs: Long? = null)

    @Serializable
    data class Chapter(val title: String, val assetId: String, val assetOffsetMs: Long = 0)

    /** How far from the start of the book the file [asset] begins. */
    fun startOf(asset: String) = assets.takeWhile { it.assetId != asset }.sumOf { it.durationMs ?: 0 }
}

/** Whether the places in the text and in the recording move together. */
@Serializable
internal data class InStep(val state: String)

/** [positionMs] is from the start of one file. */
@Serializable
internal data class Playback(
    val assetId: String,
    val positionMs: Long,
    val percentage: Double,
    val capturedAt: String,
    val revision: Int
)

@Serializable
internal data class NewPlayback(
    val assetId: String,
    val positionMs: Long,
    val capturedAt: String,
    val operationId: String,
    val baseRevision: Int,
    val manifestRevision: String
)

@Serializable
internal data class Progress(val items: List<Item>) {
    @Serializable
    data class Item(val percentage: Double, val text: Text)

    @Serializable
    data class Text(val cfi: String? = null, val page: Int? = null, val updatedAt: String? = null)
}

@Serializable
internal data class NewStatus(val status: String, val finishedAt: String? = null)

@Serializable
internal data class NewProgress(val writes: List<Write>) {
    @Serializable
    data class Write(
        val fileId: Int,
        val percentage: Double,
        val editedAt: String,
        val text: Progress.Text,
        val kind: String = "text"
    )
}

@Serializable
internal data class Highlight(
    val id: Int,
    val cfi: String? = null,
    val page: Page? = null,
    val text: String = "",
    val color: String = "",
    val note: String? = null,
    val chapterTitle: String? = null,
    val createdAt: String,
    val updatedAt: String? = null
) {
    /** From 0. */
    @Serializable
    data class Page(val page: Int)
}

@Serializable
internal data class NewHighlight(
    val cfi: String?,
    val page: Highlight.Page?,
    val bookFileId: Int?,
    val text: String,
    val color: String,
    val note: String?,
    val chapterTitle: String?
)

@Serializable
internal data class ChangedHighlight(val color: String, val note: String)

@Serializable
internal data class Bookmark(
    val id: Int,
    val clientId: String,
    val cfi: String? = null,
    /** From 0. */
    val pageIndex: Int? = null,
    val title: String,
    val note: String? = null,
    val createdAt: String,
    val updatedAt: String
)

@Serializable
internal data class NewBookmark(val cfi: String?, val page: Int?, val bookFileId: Int?, val title: String)

@Serializable
internal data class AudioBookmark(
    val id: String,
    val positionMs: Long,
    val title: String,
    val note: String? = null,
    val createdAt: String,
    val updatedAt: String
)

@Serializable
internal data class NewAudioBookmark(
    val clientId: String,
    val positionMs: Long,
    val title: String,
    val note: String?
)

@Serializable
internal data class Session(
    val sessionId: String,
    val startedAt: String,
    val endedAt: String,
    val durationSeconds: Long,
    val sessionType: String,
    val source: String = "android"
)

@Serializable
internal data class ServerVoice(
    val id: String,
    val name: String,
    val language: String = "",
    val locale: String = "",
    val providerId: String,
    val providerName: String = ""
)

@Serializable
internal data class Contents(val spine: List<Part>, val toc: Entry? = null) {
    @Serializable
    data class Part(val href: String)

    @Serializable
    data class Entry(val label: String = "", val href: String? = null, val children: List<Entry> = emptyList()) {
        fun all(): List<Entry> = listOf(this) + children.flatMap { it.all() }
    }

    /** Which files of the book each chapter is in. One that isn't in the table of contents goes on with the last. */
    fun chapters(): List<Pair<IntRange, String>> {
        val titles = toc?.children.orEmpty().flatMap { it.all() }.reversed()
            .associate { it.href?.substringBefore('#') to it.label }
        val starts = spine.indices.filter { spine[it].href in titles }
        if (starts.isEmpty()) return spine.indices.map { it..it to "" }
        return starts.mapIndexed { number, start ->
            start until (starts.getOrNull(number + 1) ?: spine.size) to titles.getValue(spine[start].href)
        }
    }
}

@Serializable
internal data class ChapterText(val sentences: List<Sentence>) {
    @Serializable
    data class Sentence(val text: String)
}

@Serializable
internal data class Speech(
    val text: String,
    val voiceId: String,
    val providerId: String,
    val speed: Double = 1.0,
    val format: String = "mp3"
)
