package org.bookduet.player

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.ByteString.Companion.encodeUtf8
import org.bookduet.library.Shelf
import org.bookduet.player.text.TextChapter
import org.bookduet.player.text.olderSentences
import org.bookduet.sources.Corrections
import org.bookduet.sources.Narration
import org.bookduet.sources.Narration.Placed
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.Sources

/** [work], read by a [voice] of the server [source]. */
internal data class Narrating(val source: String, val work: Long, val voice: String)

/** Its place in the text of a [copy]: another copy may be divided in another way. */
internal data class ChapterOf(val copy: Long, val number: Int)

/** The server is there, and its voice doesn't manage. */
internal class ServerCantSay(cause: SourceProblem) : IOException("the server can't say it", cause)

/** What the voices of servers say, and those sentences of it that the reader keeps on the phone. */
@SingleIn(AppScope::class)
@Inject
internal class SavedSentences(
    context: Context,
    private val sources: Sources,
    private val shelf: Shelf,
    scope: CoroutineScope
) {
    private val all = File(context.filesDir, "voices")

    private val changed = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Something is said otherwise from now on. */
    val changes: SharedFlow<Unit> = changed

    init {
        // Whole chapters, as servers made them before the phone sent them its text.
        scope.launch(Dispatchers.IO) {
            listOf(File(context.filesDir, "narration"), File(context.cacheDir, "aloud"))
                .forEach { it.deleteRecursively() }
        }
    }

    suspend fun narration(source: String): Narration =
        sources.source(source)?.narration ?: throw SourceProblem.NotFound()

    fun of(reading: Narrating) = SavedReading(
        // Named by a digest: what a server calls a voice needn't be a name of a file.
        all.resolve("${reading.work}/${nameOf("${reading.source}\n${reading.voice}")}")
    ) { sentence -> narration(reading.source).say(sentence, reading.voice, nameOf(reading.work)) }

    /**
     * How servers are told which book it is. Not by its text: another copy, or a new way to divide it into sentences,
     * is still the book whose words the reader has corrected.
     */
    suspend fun nameOf(work: Long): String = bookOf(work).name

    suspend fun bookOf(work: Long): Corrections.Book {
        val book = shelf.book(work).first()?.work ?: throw SourceProblem.NotFound()
        return Corrections.Book(nameOf(book.title, book.author), book.title)
    }

    /** The books of which anything is on the phone. */
    suspend fun works(): List<Long> = withContext(Dispatchers.IO) {
        all.list().orEmpty().mapNotNull { it.toLongOrNull() }
    }

    fun tellChange() {
        changed.tryEmit(Unit)
    }

    /** Whether anything of [work] is on the phone, by whichever voice. */
    suspend fun hasAnyOf(work: Long): Boolean = withContext(Dispatchers.IO) {
        all.resolve("$work").listFiles().orEmpty().any { SavedReading(it).hasAny() }
    }

    companion object {
        /** What servers call a book. Ours makes the same name itself. */
        fun nameOf(title: String, author: String): String = nameOf("$title\n$author".lowercase())

        fun nameOf(text: String): String = text.encodeUtf8().sha256().hex()
    }
}

/** What the file with the sound of a sentence is called: [own], or [older] as it was before paragraphs counted. */
internal class FileNames(sentence: Placed) {
    val own = SavedSentences.nameOf(
        (listOf("${sentence.at}") + sentence.paragraph + sentence.next.orEmpty()).joinToString("\n")
    )
    val older = SavedSentences.nameOf(sentence.text)
}

/**
 * When all of [chapter] was there before sentences were taken apart as they are now, the names of the parts that are
 * of no use any more. Then only what they were parts of is missing, which the reader didn't throw away.
 */
internal fun Set<String>.partsBefore(chapter: TextChapter): List<String>? {
    if (isEmpty()) return null
    return chapter.placed().filter { FileNames(it).own !in this }.flatMap { sentence ->
        val parts = olderSentences(sentence.text) { SavedSentences.nameOf(it) in this } ?: return null
        if (parts.size > 1) parts.map { SavedSentences.nameOf(it) } else emptyList()
    }
}

/** Whether all of these are among the names of files. */
internal fun Set<String>.haveAll(all: List<FileNames>) = all.all { it.own in this || it.older in this }

/** One voice's reading of one book: a file in [folder] for each sentence. [ask] has the server say one. */
internal class SavedReading(
    private val folder: File,
    private val ask: suspend (Placed) -> ByteArray = { throw SourceProblem.NotFound() }
) : Sayer {
    val wishes = Wishes(folder)

    /** From the phone, or else from the server. */
    override suspend fun say(sentence: Placed, to: File): File =
        kept(sentence) ?: to.apply { writeBytes(asked(sentence)) }

    /** What goes wrong here is about the voice: the file of the book is fine. */
    private suspend fun asked(sentence: Placed): ByteArray = try {
        ask(sentence)
    } catch (problem: SourceProblem.NotFound) {
        throw ServerCantSay(problem)
    } catch (problem: SourceProblem.Broken) {
        throw ServerCantSay(problem)
    }

    suspend fun save(sentence: Placed) = withContext(Dispatchers.IO) {
        if (kept(sentence) != null) return@withContext
        val to = folder.resolve(FileNames(sentence).own)
        folder.mkdirs()
        val half = File("${to.path}.half")
        half.writeBytes(ask(sentence))
        if (!half.renameTo(to)) throw IOException("Can't keep a sentence")
    }

    /** The names of the sentences that are on the phone. */
    fun names(): Set<String> = folder.list().orEmpty().filter { '.' !in it }.toSet()

    /** Takes the sentences called [names] from the phone. */
    fun forget(names: Set<String>) = names.forEach { folder.resolve(it).delete() }

    suspend fun hasAny(): Boolean = withContext(Dispatchers.IO) { folder.list().orEmpty().any { '.' !in it } }

    fun remove() {
        folder.deleteRecursively()
    }

    private fun kept(sentence: Placed): File? =
        FileNames(sentence).let { listOf(it.own, it.older) }.map(folder::resolve).firstOrNull(File::exists)
}

/**
 * The chapters that the reader asked for and that aren't there yet, so that they still come after a restart. Some come
 * only [onceMade]: the server reads them ahead.
 */
internal class Wishes(private val folder: File) {
    fun add(chapter: ChapterOf, onceMade: Boolean = false) {
        remove(chapter)
        folder.mkdirs()
        file(chapter, if (onceMade) OnceMade else Mark).createNewFile()
    }

    fun remove(chapter: ChapterOf) = Marks.forEach { file(chapter, it).delete() }

    fun all(): List<ChapterOf> = now() + onceMade()

    fun now() = with(Mark)

    fun onceMade() = with(OnceMade)

    private fun with(mark: String) = folder.list().orEmpty().filter { it.endsWith(mark) }
        .map { name -> name.split('.').let { ChapterOf(it[0].toLong(), it[1].toInt()) } }.sortedBy { it.number }

    private fun file(chapter: ChapterOf, mark: String) = 
        folder.resolve("${chapter.copy}.${chapter.number}$mark")

    private companion object {
        const val Mark = ".wanted"
        const val OnceMade = ".later"
        val Marks = listOf(Mark, OnceMade)
    }
}
