package org.bookduet.player

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.io.IOException
import java.time.Clock
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.bookduet.library.ListenChoices
import org.bookduet.library.Narrated
import org.bookduet.library.Narrated.State
import org.bookduet.library.Narrations
import org.bookduet.library.ReadingVoice
import org.bookduet.library.Ready
import org.bookduet.library.Settings
import org.bookduet.library.Shelf
import org.bookduet.library.ShelfBook
import org.bookduet.library.Voice
import org.bookduet.sources.Narration
import org.bookduet.sources.SourceProblem
import org.bookduet.store.Answer
import org.bookduet.store.Answers
import org.bookduet.store.isAudio

/** Books read by a voice of the reader's server: which chapters there are, and bringing them to the phone. */
@ContributesBinding(AppScope::class)
@SingleIn(AppScope::class)
@Inject
class ServerNarrations internal constructor(
    private val shelf: Shelf,
    private val voices: MachineVoices,
    private val files: NarrationFiles,
    private val settings: Settings,
    private val answers: Answers,
    private val ready: Ready,
    private val clock: Clock,
    private val scope: CoroutineScope
) : Narrations {
    private data class Task(val work: Long, val narrating: Narrating, val chapter: Int)

    private val states = MutableStateFlow<Map<Task, State>>(emptyMap())

    /** Counts what was taken from the phone, which [states] says nothing of. */
    private val removed = MutableStateFlow(0)
    private val running = ConcurrentHashMap<Task, Job>()

    /** A voice reads one chapter at a time, in the order they were asked for. */
    private val turn = Semaphore(1)
    private val inOrder = Dispatchers.Default.limitedParallelism(1)

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun of(work: Long): Flow<Narrated?> = shelf.book(work).flatMapLatest { book ->
        if (book == null) return@flatMapLatest flowOf(null)
        combine(voices.of(book.language()), settings.of(ListenChoices.voiceOf(work))) { all, last ->
            val able = all.onServer.filter { book.keyIn(it.source) != null }
            Triple(
                able,
                able.find { it.asVoice() == last } ?: able.find { it == all.chosen } ?: able.firstOrNull(),
                all.all
            )
        }.distinctUntilChanged().flatMapLatest { (able, own, all) ->
            if (own != null) narrated(book, own, able) else if (all) flowOf(null) else emptyFlow()
        }
    }

    private fun narrated(book: ShelfBook, voice: ReadingVoice.OnServer, all: List<ReadingVoice.OnServer>) =
        Narrating(voice.source, checkNotNull(book.keyIn(voice.source)), voice.voice).let { narrating ->
            files.asked(narrating).forEach { save(Task(book.work.id, narrating, it)) }
            combine(chapters(narrating), states, removed) { (chapters, server), now, _ ->
                val line = lineOf(chapters)
                Narrated(
                    voice.source,
                    all,
                    voice.voice,
                    chapters.mapIndexed { index, chapter ->
                        val state = if (files.isSaved(narrating, chapter.number)) State.Saved else null
                        Narrated.Chapter(
                            chapter.number,
                            chapter.title,
                            chapter.minutes,
                            line.startOf(index),
                            state ?: now[Task(book.work.id, narrating, chapter.number)] ?: State.OnServer
                        )
                    },
                    server
                )
            }
        }

    internal data class Listed(val chapters: List<Narration.Chapter>, val by: Narrated.Server)

    /** The chapters as they were known, then as the server has them now. */
    internal fun chapters(narrating: Narrating): Flow<Listed> = flow {
        val question = with(narrating) { "narration?$source?$key?$voice" }
        val known = answers.to(question).first()?.let { Json.decodeFromString<List<Known>>(it.body) }
            ?.map { Narration.Chapter(it.number, it.title, it.minutes, it.made) }
        if (known != null) emit(Listed(known, Narrated.Server.Asked))
        try {
            val now = files.narration(narrating.source).chapters(narrating.key, narrating.voice)
            answers.put(
                Answer(
                    question,
                    Json.encodeToString(now.map { Known(it.number, it.title, it.minutes, it.made) }),
                    clock.millis()
                )
            )
            emit(Listed(now, Narrated.Server.There))
        } catch (problem: SourceProblem.NotFound) {
            emit(Listed(known ?: throw problem, Narrated.Server.Gone))
        } catch (problem: SourceProblem) {
            emit(Listed(known ?: throw problem, Narrated.Server.Away))
        }
    }

    @Serializable
    private data class Known(val number: Int, val title: String, val minutes: Int?, val made: Double)

    override suspend fun choose(work: Long, voice: ReadingVoice.OnServer) =
        settings.set(ListenChoices.voiceOf(work), voice.asVoice())

    override suspend fun save(work: Long, chapters: List<Int>) {
        val narrating = narratingOf(work) ?: return
        val missing = chapters.filterNot { files.isSaved(narrating, it) }
        // All of them first: the last one done is the one with nothing left to ask for.
        missing.forEach { files.ask(narrating, it) }
        missing.forEach { save(Task(work, narrating, it)) }
        if (missing.isNotEmpty()) ready.awaited()
    }

    private fun save(task: Task) {
        val job = scope.launch(inOrder, CoroutineStart.LAZY) { turn.withPermit { bring(task) } }
        if (running.putIfAbsent(task, job) != null) return job.cancel()
        states.update { it + (task to State.Waiting) }
        job.invokeOnCompletion { running.remove(task, job) }
        job.start()
    }

    private suspend fun bring(task: Task) {
        val end = try {
            files.save(task.narrating, task.chapter) { made ->
                states.update { it + (task to State.Coming(made)) }
            }
            State.Saved
        } catch (_: IOException) {
            State.Failed
        } catch (_: SourceProblem) {
            State.Failed
        }
        states.update { it + (task to end) }
        if (end == State.Saved && files.asked(task.narrating).isEmpty()) ready.voice(task.work)
    }

    override suspend fun stop(work: Long, chapter: Int) {
        val task = Task(work, narratingOf(work) ?: return, chapter)
        files.forget(task.narrating, chapter)
        running.remove(task)?.cancel()
        states.update { it - task }
    }

    override suspend fun remove(work: Long) {
        val narrating = narratingOf(work) ?: return
        running.keys.filter { it.narrating == narrating }.forEach { running.remove(it)?.cancel() }
        files.remove(narrating)
        states.update { all -> all.filterKeys { it.narrating != narrating } }
        removed.update { it + 1 }
    }

    private suspend fun narratingOf(work: Long): Narrating? {
        val book = shelf.book(work).first() ?: return null
        val shown = of(work).first() ?: return null
        return Narrating(shown.source, book.keyIn(shown.source) ?: return null, shown.voice)
    }
}

internal fun ReadingVoice.OnServer.asVoice() = Voice.Server(source, voice)

/** What the server [source] calls the text of the book. Null when it has none. */
internal fun ShelfBook.keyIn(source: String): String? = copies.find { it.source == source && !it.isAudio }?.key

/** Throws a [SourceProblem]: [SourceProblem.NotFound] also when the server can't read this book. */
internal suspend fun ServerNarrations.chaptersOf(
    book: ShelfBook,
    voice: Voice.Server
): Pair<Narrating, List<Narration.Chapter>> {
    val key = book.keyIn(voice.source) ?: throw SourceProblem.NotFound()
    val narrating = Narrating(voice.source, key, voice.voice)
    return narrating to chapters(narrating).first().chapters
}

internal fun ShelfBook.language(): String = work.language ?: Locale.getDefault().language
