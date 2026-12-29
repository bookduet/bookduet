package org.bookduet.player

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.bookduet.library.Narrated.State
import org.bookduet.library.Ready
import org.bookduet.library.Shelf
import org.bookduet.player.text.TextChapter
import org.bookduet.sources.SourceProblem
import org.bookduet.store.Books
import org.bookduet.store.SavingState
import org.bookduet.store.Savings

/** Brings chapters that a server's voice reads to the phone, sentence by sentence. */
@SingleIn(AppScope::class)
@Inject
internal class Bringing(
    private val shelf: Shelf,
    private val books: Books,
    private val savings: Savings,
    private val sentences: SavedSentences,
    private val ready: Ready,
    private val scope: CoroutineScope
) {
    data class Task(val narrating: Narrating, val chapter: ChapterOf)

    private val running = ConcurrentHashMap<Task, Job>()

    /** A voice reads one chapter at a time, in the order they were asked for. */
    private val turn = Semaphore(1)
    private val inOrder = Dispatchers.Default.limitedParallelism(1)

    private val all = MutableStateFlow<Map<Task, State>>(emptyMap())

    /** Of what isn't on the phone yet: the files tell the rest. */
    val states: StateFlow<Map<Task, State>> = all

    /** False when it is on its way already. It goes on only as long as it [mayGoOn], and is left as it is then. */
    fun bring(task: Task, chapter: TextChapter, mayGoOn: suspend () -> Boolean = { true }): Boolean {
        val job = scope.launch(inOrder, CoroutineStart.LAZY) { bringNow(task, chapter, mayGoOn) }
        if (running.putIfAbsent(task, job) != null) {
            job.cancel()
            return false
        }
        all.update { it + (task to State.Waiting) }
        job.invokeOnCompletion { running.remove(task, job) }
        job.start()
        return true
    }

    private suspend fun bringNow(task: Task, chapter: TextChapter, mayGoOn: suspend () -> Boolean) {
        val saved = sentences.of(task.narrating)
        try {
            turn.withPermit {
                chapter.sentences.forEachIndexed { index, sentence ->
                    if (!mayGoOn()) return over(task) { it - task }
                    all.update { it + (task to State.Coming(index.toDouble() / chapter.sentences.size)) }
                    patiently { saved.save(sentence.text) }
                }
            }
            all.update { it + (task to State.Waiting) }
            fileOf(task)
            saved.wishes.remove(task.chapter)
            val isLast = saved.wishes.all().none { it.copy == task.chapter.copy }
            over(task) { it - task }
            if (isLast) ready.voice(task.narrating.work)
        } catch (_: IOException) {
            over(task) { it + (task to State.Failed) }
        } catch (_: SourceProblem) {
            over(task) { it + (task to State.Failed) }
        }
    }

    /** It can be asked for again by the time that anybody hears of it. */
    private suspend fun over(task: Task, change: (Map<Task, State>) -> Map<Task, State>) {
        running.remove(task, currentCoroutineContext().job)
        all.update(change)
    }

    /**
     * Waits for the book itself, which may be kept for Wi-Fi: without a connection nothing is heard without it. Throws
     * an [IOException] when it doesn't come, because it couldn't be fetched or the reader stopped it.
     */
    private suspend fun fileOf(task: Task) {
        val id = task.chapter.copy
        combine(shelf.book(task.narrating.work), savings.all()) { _, coming -> coming.find { it.copy == id } }
            .first { coming ->
                // Asked now: it is noted as saved before it is no longer coming.
                val isHere = books.copy(id)?.let { it.saved != null } != false
                if (!isHere && (coming == null || coming.state == SavingState.Failed)) throw IOException("No book")
                isHere
            }
    }

    /** A chapter takes minutes, and a connection may be lost for a while. */
    private suspend fun patiently(save: suspend () -> Unit) {
        val retries = Retries()
        while (true) {
            try {
                return save()
            } catch (problem: SourceProblem.Unreachable) {
                delay(retries.next() ?: throw problem)
            }
        }
    }

    /** The same, and nothing more is written when it returns. */
    suspend fun end(isMeant: (Task) -> Boolean) {
        val jobs = running.filterKeys(isMeant).values.toList()
        stop(isMeant)
        jobs.joinAll()
    }

    /** Stops what [isMeant], and forgets how far it was. */
    fun stop(isMeant: (Task) -> Boolean) {
        running.keys.filter(isMeant).forEach { running.remove(it)?.cancel() }
        all.update { now -> now.filterKeys { !isMeant(it) } }
    }
}
