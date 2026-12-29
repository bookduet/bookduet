package org.bookduet.player

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.ByteString.Companion.encodeUtf8
import org.bookduet.sources.Narration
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
internal class SavedSentences(context: Context, private val sources: Sources, scope: CoroutineScope) {
    private val all = File(context.filesDir, "voices")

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
    ) { text -> narration(reading.source).say(text, reading.voice) }

    /** Whether anything of [work] is on the phone, by whichever voice. */
    suspend fun hasAnyOf(work: Long): Boolean = withContext(Dispatchers.IO) {
        all.resolve("$work").listFiles().orEmpty().any { SavedReading(it).hasAny() }
    }

    companion object {
        /** The name of the file with [text]. */
        fun nameOf(text: String): String = text.encodeUtf8().sha256().hex()
    }
}

/** One voice's reading of one book: a file in [folder] for each sentence. [ask] has the server say one. */
internal class SavedReading(
    private val folder: File,
    private val ask: suspend (String) -> ByteArray = { throw SourceProblem.NotFound() }
) : Sayer {
    val wishes = Wishes(folder)

    /** From the phone, or else from the server. */
    override suspend fun say(text: String, to: File): File =
        file(text).takeIf { it.exists() } ?: to.apply { writeBytes(asked(text)) }

    /** What goes wrong here is about the voice: the file of the book is fine. */
    private suspend fun asked(text: String): ByteArray = try {
        ask(text)
    } catch (problem: SourceProblem.NotFound) {
        throw ServerCantSay(problem)
    } catch (problem: SourceProblem.Broken) {
        throw ServerCantSay(problem)
    }

    suspend fun save(text: String) = withContext(Dispatchers.IO) {
        val to = file(text)
        if (to.exists()) return@withContext
        folder.mkdirs()
        val half = File("${to.path}.half")
        half.writeBytes(ask(text))
        if (!half.renameTo(to)) throw IOException("Can't keep a sentence")
    }

    /** The names of the sentences that are on the phone. */
    fun names(): Set<String> = folder.list().orEmpty().filter { '.' !in it }.toSet()

    suspend fun hasAny(): Boolean = withContext(Dispatchers.IO) { folder.list().orEmpty().any { '.' !in it } }

    fun remove() {
        folder.deleteRecursively()
    }

    private fun file(text: String) = folder.resolve(SavedSentences.nameOf(text))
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
