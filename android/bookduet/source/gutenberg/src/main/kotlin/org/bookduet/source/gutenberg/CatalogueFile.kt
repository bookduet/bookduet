package org.bookduet.source.gutenberg

import java.io.File
import java.io.IOException
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.bookduet.sources.FreeLibrary.Companion.Asker
import org.bookduet.sources.Genre
import org.bookduet.sources.Names
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.Web
import org.bookduet.store.plainText
import org.bookduet.store.samenessOf

/** What the catalogue says of a book. */
internal class Listed(
    val number: String,
    val language: String,
    val title: String,
    val author: String,
    val genres: List<String>
)

/**
 * The list of all books, some 80,000, which Gutenberg makes anew every week for programs. It is kept in [folder] one
 * book on a line, the best known first, with the words it is found by.
 */
internal class CatalogueFile(
    private val folder: File,
    http: OkHttpClient,
    private val clock: Clock,
    /** The app's: the list goes on coming when the search that wanted it is left. */
    private val scope: CoroutineScope
) {
    private val web = Web(http, "https://www.gutenberg.org/cache/epub/feeds".toHttpUrl(), Asker)
    private val books = folder.resolve("books")
    private val kinds = Kinds()
    private var coming: Deferred<SourceProblem?>? = null

    suspend fun find(text: String, language: String?, limit: Int, genre: Genre? = null) = withContext(Dispatchers.IO) {
        refresh()
        val words = plainText(text).split(' ').filter { it.isNotEmpty() }
        val found = books.useLines { lines ->
            val all = lines.map { it.split('\t') }.filter { fields ->
                (language == null || fields[Language] == language) && words.all { it in fields[Words] } &&
                    (genre == null || genre.name in fields.getOrNull(Kind).orEmpty().split('|'))
            }
            // The first of the best are the first lines; with words the title that is just those goes before them.
            if (words.isEmpty()) all.take(limit * Editions).toList()
            else all.toList().sortedBy { plainText(it[Title]) != words.joinToString(" ") }
        }
        found.map { Listed(it[Number], it[Language], it[Title], it[Author], it[Genres].split('|').filter(::isSaid)) }
            .distinctBy { samenessOf(it.title, it.author) ?: it.number }.take(limit)
    }

    /** Waits for the list only when there is no older one to go on with. */
    private suspend fun refresh() {
        val since = books.lastModified().takeIf { it > 0 }
        if (since != null && clock.millis() - since < Week.toMillis()) return
        val new = synchronized(this) {
            coming?.takeIf { it.isActive } ?: scope.async(Dispatchers.IO) { problemOf { download(since) } }
                .also { coming = it }
        }
        if (since == null) new.await()?.let { throw it }
    }

    private suspend fun problemOf(work: suspend () -> Unit): SourceProblem? = try {
        work()
        null
    } catch (problem: SourceProblem) {
        problem
    }

    private suspend fun download(since: Long?) {
        folder.mkdirs()
        val packed = folder.resolve("packed")
        val new = web.ask(web.address("pg_catalog.csv.gz"), {
            since?.let { header("If-Modified-Since", HttpDate.format(Instant.ofEpochMilli(it))) }
        }) { answer ->
            if (answer.code != Unchanged) {
                web.good(Web.Answer(answer.code, answer.headers, "", answer.request.url))
                packed.outputStream().use(answer.body.byteStream()::copyTo)
            }
            answer.code != Unchanged
        }
        try {
            if (new) write(packed)
            books.setLastModified(clock.millis())
        } catch (problem: IOException) {
            throw SourceProblem.OtherServer(null, problem)
        } finally {
            packed.delete()
        }
    }

    /** Read twice, first for the best known: sorting it would need all of it in memory. */
    private fun write(packed: File) {
        val made = folder.resolve("made")
        made.bufferedWriter().use { to ->
            listOf(true, false).forEach { best ->
                eachBook(packed) { if ((Best in it["Bookshelves"].orEmpty()) == best) to.appendLine(lineOf(it)) }
            }
        }
        made.renameTo(books)
    }

    private fun eachBook(packed: File, look: (Map<String, String>) -> Unit) =
        GZIPInputStream(packed.inputStream()).bufferedReader().use { from ->
            val rows = csv(from).iterator()
            val names = if (rows.hasNext()) rows.next() else return@use
            rows.asSequence().map { names.zip(it).toMap() }.filter { it["Type"] == "Text" }.forEach(look)
        }

    private fun lineOf(book: Map<String, String>): String {
        val language = book["Language"].orEmpty().substringBefore(';')
        val title = Names.title(book["Title"].orEmpty())
        val people = book["Authors"].orEmpty().split("; ")
        // "[Editor]", "[Translator]": who wrote it has nothing after the name.
        val authors = people.filterNot { it.endsWith("]") }.map(Names::person)
        val author = authors.joinToString(", ") { if (language == "ru") Names.inRussian(it) else it }
        val genres = book["Bookshelves"].orEmpty().split("; ").filter { it.startsWith(Genre) }
        val words = plainText("$title $author ${authors.joinToString(" ")}")
        return listOf(
            book["Text#"].orEmpty(),
            language,
            words,
            title,
            author,
            genres.joinToString("|") { it.removePrefix(Genre) },
            kinds.of(book["Subjects"].orEmpty(), genres).joinToString("|") { it.name }
        ).joinToString("\t") { it.replace(Regex("\\s+"), " ") }
    }

    private fun isSaid(text: String) = text.isNotEmpty()

    private companion object {
        /** Where gutenberg.org/ebooks/offline_catalogs.html tells programs to get it. The mirror is slower. */
        const val Number = 0
        const val Language = 1
        const val Words = 2
        const val Title = 3
        const val Author = 4
        const val Genres = 5

        /** What [Kinds] makes of them. An older version of the app didn't write it. */
        const val Kind = 6
        const val Best = "Best Books Ever"
        const val Genre = "Category: "
        const val Unchanged = 304

        /** Of one book there are seldom more. */
        const val Editions = 3
        val Week: Duration = Duration.ofDays(7)
        val HttpDate: DateTimeFormatter = DateTimeFormatter.RFC_1123_DATE_TIME.withZone(ZoneOffset.UTC)
    }
}
