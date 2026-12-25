package org.bookduet.source.librivox

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.bookduet.sources.Facts
import org.bookduet.sources.FreeLibrary
import org.bookduet.sources.Genre
import org.bookduet.sources.Opened
import org.bookduet.sources.R as Shared
import org.bookduet.sources.SourceKind
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.Web
import org.bookduet.store.Copy
import org.bookduet.store.FoundBook
import org.bookduet.store.hasWords
import org.bookduet.store.plainText

/**
 * LibriVox. Its recordings are kept at the Internet Archive, whose search and files are open to programs
 * (archive.org/developers and archive.org/robots.txt, read in December 2026). LibriVox has a search of its own, but it
 * knows neither languages nor what is heard most, and asks to be spared.
 */
@ContributesIntoSet(AppScope::class, binding = binding<SourceKind>())
@Inject
class LibriVox(http: OkHttpClient) :
    FreeLibrary("librivox", R.string.librivox, R.string.librivox_about, Shared.drawable.source_headphones, place = 2) {
    private val web = Web(http, "https://archive.org".toHttpUrl(), Asker)
    override val picturesAt = "archive.org"
    private val one = Mutex()
    private var russian = emptyList<Recording>()

    override suspend fun find(text: String, language: String?, audio: Boolean?, limit: Int): List<FoundBook> {
        if (audio == false) return emptyList()
        if (language == Russian || language == null && Cyrillic.containsMatchIn(text)) return inRussian(text, limit)
        val words = plainText(text).split(' ').filter { it.isNotEmpty() }
        return ask(words.map { "(title:$it OR creator:$it)" } + inLanguage(language), limit)
            .map { it.asFound(coverOf(it)) }
    }

    override suspend fun ofGenre(genre: Genre, language: String?, audio: Boolean?, limit: Int): List<FoundBook> {
        if (audio == false) return emptyList()
        val names = genre.english.joinToString(" OR ") { "\"$it\"" }
        return ask(listOf("subject:($names)", inLanguage(language)), limit).map { it.asFound(coverOf(it)) }
    }

    /** The pages LibriVox has there for its own use have none. */
    private fun inLanguage(language: String?) =
        language?.let { "language:(${Facts.names(it).filter { ' ' !in it }.joinToString(" OR ")})" } ?: "language:*"

    /**
     * There are fewer than a hundred. Most have their names in English, or in both languages, so the search there
     * wouldn't find them by the Russian ones.
     */
    private suspend fun inRussian(text: String, limit: Int): List<FoundBook> {
        val all = one.withLock {
            russian.ifEmpty { ask(listOf("language:(rus OR Russian)"), MostRussian).also { russian = it } }
        }
        return all.map { it to it.asFound(coverOf(it)) }
            .filter { (said, book) -> hasWords("${book.title} ${book.author} ${said.title} ${said.creators}", text) }
            .map { it.second }.take(limit)
    }

    @Suppress("SpreadOperator") // A few words.
    private suspend fun ask(what: List<String>, limit: Int): List<Recording> = web.get<Answer>(
        "advancedsearch.php",
        "q" to (listOf("collection:librivoxaudio") + what).joinToString(" AND "),
        *Recording.Asked.map { "fl[]" to it }.toTypedArray(),
        "sort[]" to "downloads desc",
        "rows" to limit,
        "output" to "json"
    ).response.docs.filter { it.isBook }

    private fun coverOf(recording: Recording) = "${web.address("services/img/${recording.identifier}")}"

    override suspend fun details(book: FoundBook): FoundBook {
        val bytes = chapters(book.key).sumOf { it.size?.toLongOrNull() ?: 0 }
        return book.copy(files = book.files.map { it.copy(bytes = bytes) })
    }

    override suspend fun open(copy: Copy) = Opened.Parts(
        chapters(copy.key).map { chapter ->
            val address = web.base.newBuilder().addPathSegment("download").addPathSegment(copy.key)
                .addPathSegments(chapter.name).build()
            Opened.Part(Opened.There(address, AskerHeaders), chapter.title, chapter.seconds?.times(Second))
        }
    )

    /** In 64 kbit, which is made for listening on the way; the others are twice as large and sound the same. */
    private suspend fun chapters(id: String): List<Files.File> {
        val files = web.get<Files>("metadata/$id").files
        return listOf("64Kbps MP3", "VBR MP3", "128Kbps MP3").map { format -> files.filter { it.format == format } }
            .firstOrNull { it.isNotEmpty() }?.sortedWith(compareBy({ it.number }, { it.name }))
            ?: throw SourceProblem.NotFound()
    }

    private companion object {
        const val MostRussian = 500
        const val Second = 1000L
    }
}

internal const val Russian = "ru"
internal val Cyrillic = Regex("\\p{IsCyrillic}")
