package org.bookduet.player

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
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
import org.bookduet.player.text.NoWords
import org.bookduet.player.text.TextChapter
import org.bookduet.sources.Saver

/** Books as a voice of the reader's server reads them, and bringing chapters to the phone, sentence by sentence. */
@Suppress("TooManyFunctions") // One for each thing the reader does with them.
@ContributesBinding(AppScope::class)
@SingleIn(AppScope::class)
@Inject
class ServerNarrations internal constructor(
    private val shelf: Shelf,
    private val voices: MachineVoices,
    private val looked: LookedAt,
    private val sentences: SavedSentences,
    private val bringing: Bringing,
    private val made: MadeBooks,
    private val saver: Saver,
    private val settings: Settings,
    private val ready: Ready
) : Narrations {
    /** Counts what was taken from the phone, which [bringing] says nothing of. */
    private val removed = MutableStateFlow(0)

    private data class Voiced(val own: ReadingVoice.OnServer?, val all: List<ReadingVoice.OnServer>, val by: By)

    private typealias By = Narrated.Server

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun of(work: Long): Flow<Narrated?> = shelf.book(work)
        .distinctUntilChanged { one, other -> one?.copies == other?.copies && one?.work == other?.work }
        .flatMapLatest { book -> if (book == null) flowOf(null) else of(book) }
        .catch { if (it is NoWords) emit(null) else throw it }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun of(book: ShelfBook): Flow<Narrated?> = flow {
        var read: LookedAt.Read? = null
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
                        val known = read ?: looked.at(book).also { read = it }
                        narrated(Narrating(now.own.source, book.work.id, now.own.voice), known, now)
                    }
                    now.by == By.Asked -> flow {}
                    else -> flowOf(null)
                }
            }
        )
    }.flowOn(Dispatchers.IO)

    private fun narrated(narrating: Narrating, read: LookedAt.Read, voiced: Voiced): Flow<Narrated> {
        val text = read.text
        val line = lineOf(text)
        val names = text.chapters.map { it.names() }
        val reading = sentences.of(narrating)
        if (read.copy.saved != null) completed(reading, read, names)
        reading.wishes.now().filter { it.copy == read.copy.id }.forEach { chapter ->
            text.chapters.getOrNull(chapter.number)?.let { bringing.bring(Task(narrating, chapter), it) }
        }
        val told = made.of(narrating, read, isThere = voiced.by == By.There)
        return combine(bringing.states, removed, told) { now, _, told ->
            val saved = reading.names()
            val chapters = text.chapters.mapIndexed { index, chapter ->
                val start = line.chapters[index].at
                Narrated.Chapter(
                    index,
                    chapter.title,
                    ((line.endOf(index) - start) / MillisPerMinute).roundToInt().coerceAtLeast(1),
                    start,
                    // Without the text itself nothing is heard where there is no connection.
                    if (read.copy.saved != null && saved.haveAll(names[index])) State.Saved
                    else now[Task(narrating, ChapterOf(read.copy.id, index))]
                        ?: State.OnServer(told.made.getOrElse(index) { 0.0 })
                )
            }
            Narrated(
                narrating.source, voiced.all, narrating.voice, chapters, voiced.by, told.state, saved.isNotEmpty()
            )
        }.distinctUntilChanged()
    }

    /** Chapters that were whole before sentences were taken apart as they are now will be whole again. */
    private fun completed(reading: SavedReading, read: LookedAt.Read, names: List<List<FileNames>>) {
        val saved = reading.names()
        val parts = names.indices.filter { !saved.haveAll(names[it]) }
            .mapNotNull { index -> saved.partsBefore(read.text.chapters[index])?.let { index to it } }
        parts.forEach { (index) -> reading.wishes.add(ChapterOf(read.copy.id, index)) }
        // Only once: else a chapter that the reader stops would begin again.
        val used = names.flatten().flatMap { listOf(it.own, it.older) }.toSet()
        reading.forget(parts.flatMap { it.second }.toSet() - used)
    }

    override suspend fun choose(work: Long, voice: ReadingVoice.OnServer) =
        settings.set(ListenChoices.voiceOf(work), voice.asVoice())

    override suspend fun save(work: Long, chapters: List<Int>) = withContext(Dispatchers.IO) {
        val narrating = looked.narratingOf(work) ?: return@withContext
        save(narrating, looked.readOf(work) ?: return@withContext, chapters)
    }

    internal suspend fun save(narrating: Narrating, read: LookedAt.Read, chapters: List<Int>) {
        val missing = missing(narrating, read, chapters)
        // All of them first: the last one done is the one with nothing left to ask for.
        missing.forEach { sentences.of(narrating).wishes.add(it) }
        missing.forEach { bringing.bring(Task(narrating, it), read.text.chapters[it.number]) }
        if (missing.isNotEmpty()) ready.awaited()
    }

    /** Which of [chapters] aren't on the phone. The book itself is fetched if it isn't either. */
    private suspend fun missing(narrating: Narrating, read: LookedAt.Read, chapters: Iterable<Int>): List<ChapterOf> {
        val copy = shelf.book(read.work).first()?.copies?.find { it.id == read.copy.id } ?: return emptyList()
        if (copy.saved == null) saver.save(listOf(copy))
        val saved = sentences.of(narrating).names()
        return chapters.filter { number ->
            read.text.chapters.getOrNull(number)?.let { copy.saved == null || !saved.haveAll(it.names()) } == true
        }.map { ChapterOf(copy.id, it) }
    }

    override suspend fun stop(work: Long, chapter: Int) {
        val copy = looked.readOf(work)?.copy ?: return
        val task = Task(looked.narratingOf(work) ?: return, ChapterOf(copy.id, chapter))
        sentences.of(task.narrating).wishes.remove(task.chapter)
        bringing.stop { it == task }
    }

    override suspend fun make(work: Long, atNight: Boolean, bring: Boolean) = withContext(Dispatchers.IO) {
        val narrating = looked.narratingOf(work) ?: return@withContext
        val read = looked.of(work) ?: return@withContext
        val missing = if (bring) missing(narrating, read, read.text.chapters.indices) else emptyList()
        made.make(narrating, read, atNight, missing)
        if (missing.isNotEmpty()) ready.awaited()
    }

    override suspend fun stopMaking(work: Long) = withContext(Dispatchers.IO) {
        val narrating = looked.narratingOf(work) ?: return@withContext
        made.stop(narrating, looked.of(work) ?: return@withContext)
    }

    override suspend fun remove(work: Long) = withContext(Dispatchers.IO) {
        val narrating = looked.narratingOf(work) ?: return@withContext
        bringing.stop { it.narrating == narrating }
        sentences.of(narrating).remove()
        removed.update { it + 1 }
    }

    private companion object {
        const val MillisPerMinute = 60_000.0
    }
}

internal fun TextChapter.names() = placed().map(::FileNames)
