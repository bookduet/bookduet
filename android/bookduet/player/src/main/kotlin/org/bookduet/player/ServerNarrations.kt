package org.bookduet.player

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.bookduet.library.ListenChoices
import org.bookduet.library.Narrated
import org.bookduet.library.Narrated.State
import org.bookduet.library.Narrations
import org.bookduet.library.ReadingVoice
import org.bookduet.library.Ready
import org.bookduet.library.Settings
import org.bookduet.library.Shelf
import org.bookduet.library.ShelfBook
import org.bookduet.player.Bringing.Task
import org.bookduet.player.text.BookText
import org.bookduet.player.text.NoWords
import org.bookduet.player.text.TextChapter
import org.bookduet.sources.Saver
import org.bookduet.sources.SourceProblem
import org.bookduet.store.Copy

/** Books as a voice of the reader's server reads them, and bringing chapters to the phone, sentence by sentence. */
@ContributesBinding(AppScope::class)
@SingleIn(AppScope::class)
@Inject
class ServerNarrations internal constructor(
    private val shelf: Shelf,
    private val voices: MachineVoices,
    private val texts: BookTexts,
    private val sentences: SavedSentences,
    private val bringing: Bringing,
    private val saver: Saver,
    private val settings: Settings,
    private val ready: Ready
) : Narrations {
    /** Counts what was taken from the phone, which [bringing] says nothing of. */
    private val removed = MutableStateFlow(0)

    /** The last book that was looked at: what is asked for next is of that one, also when its server is away. */
    @Volatile private var last: Read? = null

    private class Read(val work: Long, val copy: Copy, val text: BookText)

    private data class Voiced(val own: ReadingVoice.OnServer?, val all: List<ReadingVoice.OnServer>, val by: By)

    private typealias By = Narrated.Server

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun of(work: Long): Flow<Narrated?> = shelf.book(work)
        .distinctUntilChanged { one, other -> one?.copies == other?.copies && one?.work == other?.work }
        .flatMapLatest { book -> if (book == null) flowOf(null) else of(book) }
        .catch { if (it is NoWords) emit(null) else throw it }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun of(book: ShelfBook): Flow<Narrated?> = flow {
        var read: Read? = null
        val voiced = combine(
            voices.of(book.language()),
            settings.of(ListenChoices.voiceOf(book.work.id))
        ) { known, last ->
            val own = known.onServerAfter(last)
            val by = if (own?.source in known.away) By.Away else if (known.all) By.There else By.Asked
            Voiced(own, known.onServer, by)
        }
        emitAll(
            voiced.distinctUntilChanged().flatMapLatest { now ->
                when {
                    now.own != null -> {
                        val known = read ?: read(book).also { read = it }
                        narrated(Narrating(now.own.source, book.work.id, now.own.voice), known, now)
                    }
                    now.by == By.Asked -> flow {}
                    else -> flowOf(null)
                }
            }
        )
    }.flowOn(Dispatchers.IO)

    private suspend fun read(book: ShelfBook): Read =
        texts.of(book).let { (copy, text) -> Read(book.work.id, copy, text) }.also { last = it }

    private fun narrated(narrating: Narrating, read: Read, voiced: Voiced): Flow<Narrated> {
        val text = read.text
        val line = lineOf(text)
        val names = text.chapters.map { it.names() }
        val reading = sentences.of(narrating)
        reading.wishes.all().filter { it.copy == read.copy.id }.forEach { chapter ->
            text.chapters.getOrNull(chapter.number)?.let { bringing.bring(Task(narrating, chapter), it) }
        }
        return combine(bringing.states, removed) { now, _ ->
            val saved = reading.names()
            val chapters = text.chapters.mapIndexed { index, chapter ->
                val start = line.chapters[index].at
                Narrated.Chapter(
                    index,
                    chapter.title,
                    ((line.endOf(index) - start) / MillisPerMinute).roundToInt().coerceAtLeast(1),
                    start,
                    // Without the text itself nothing is heard where there is no connection.
                    if (read.copy.saved != null && saved.containsAll(names[index])) State.Saved
                    else now[Task(narrating, ChapterOf(read.copy.id, index))] ?: State.OnServer
                )
            }
            Narrated(narrating.source, voiced.all, narrating.voice, chapters, voiced.by)
        }.distinctUntilChanged()
    }

    override suspend fun choose(work: Long, voice: ReadingVoice.OnServer) =
        settings.set(ListenChoices.voiceOf(work), voice.asVoice())

    override suspend fun save(work: Long, chapters: List<Int>) = withContext(Dispatchers.IO) {
        val narrating = narratingOf(work) ?: return@withContext
        val read = readOf(work) ?: return@withContext
        val copy = shelf.book(work).first()?.copies?.find { it.id == read.copy.id } ?: return@withContext
        if (copy.saved == null) saver.save(listOf(copy))
        val reading = sentences.of(narrating)
        val saved = reading.names()
        val missing = chapters.filter { number ->
            read.text.chapters.getOrNull(number)?.let { copy.saved == null || !saved.containsAll(it.names()) } == true
        }.map { ChapterOf(copy.id, it) }
        // All of them first: the last one done is the one with nothing left to ask for.
        missing.forEach { reading.wishes.add(it) }
        missing.forEach { bringing.bring(Task(narrating, it), read.text.chapters[it.number]) }
        if (missing.isNotEmpty()) ready.awaited()
    }

    override suspend fun stop(work: Long, chapter: Int) {
        val copy = readOf(work)?.copy ?: return
        val task = Task(narratingOf(work) ?: return, ChapterOf(copy.id, chapter))
        sentences.of(task.narrating).wishes.remove(task.chapter)
        bringing.stop { it == task }
    }

    override suspend fun remove(work: Long) = withContext(Dispatchers.IO) {
        val narrating = narratingOf(work) ?: return@withContext
        bringing.stop { it.narrating == narrating }
        sentences.of(narrating).remove()
        removed.update { it + 1 }
    }

    /** What the reader sees of [work], or null when nothing of it can be read now. */
    private suspend fun readOf(work: Long): Read? = last?.takeIf { it.work == work } ?: try {
        shelf.book(work).first()?.let { read(it) }
    } catch (_: SourceProblem) {
        null
    } catch (_: NoWords) {
        null
    }

    private suspend fun narratingOf(work: Long): Narrating? {
        val book = shelf.book(work).first() ?: return null
        val known = voices.of(book.language()).first { it.onServer.isNotEmpty() || it.all }
        val voice = known.onServerAfter(settings.of(ListenChoices.voiceOf(work)).first()) ?: return null
        return Narrating(voice.source, work, voice.voice)
    }

    private companion object {
        const val MillisPerMinute = 60_000.0
    }
}

private fun TextChapter.names() = sentences.map { SavedSentences.nameOf(it.text) }

internal fun ShelfBook.language(): String = work.language ?: Locale.getDefault().language
