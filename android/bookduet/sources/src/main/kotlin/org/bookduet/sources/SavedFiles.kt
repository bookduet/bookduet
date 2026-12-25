package org.bookduet.sources

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.io.File
import java.io.IOException
import java.time.Clock
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.bookduet.store.Books
import org.bookduet.store.Copy
import org.bookduet.store.Saving
import org.bookduet.store.SavingState
import org.bookduet.store.Savings
import org.bookduet.store.SettingRows

/** What the reader chose for downloads, as the settings name it. `Choice`s for them are in `library`. */
object SavingRules {
    const val WifiOnly = "saving.wifiOnly"
    const val WifiOnlyAtFirst = true
    const val RemoveFinished = "saving.removeFinished"
    const val RemoveFinishedAtFirst = false
}

/** Android's part of downloading: it wakes the app when there is a network, also after a restart. */
interface SavingJobs {
    /** Asks for [SavedFiles.run] to be called when a network fits. Asking again changes what was asked. */
    fun ask(wifiOnly: Boolean, bytes: Long)

    fun forget()

    /** Whether there is such a network now. */
    fun fits(wifiOnly: Boolean): Boolean
}

/**
 * Saved books are in the app's own folder: one file for a copy, or a folder for an audiobook in parts. What was asked
 * for is in the database, so a download goes on after the app was closed, from where it broke off.
 */
@ContributesBinding(AppScope::class)
@SingleIn(AppScope::class)
@Inject
@Suppress("TooManyFunctions") // One for each thing that happens to a download.
class SavedFiles(
    private val context: Context,
    private val sources: Sources,
    private val books: Books,
    private val savings: Savings,
    private val settings: SettingRows,
    http: OkHttpClient,
    private val clock: Clock,
    private val jobs: SavingJobs,
    private val scope: CoroutineScope
) : Saver {
    private val running = ConcurrentHashMap<Long, Job>()
    private val turns = Semaphore(AtOnce)
    private val files = Files(context, http)

    override suspend fun save(copies: List<Copy>) {
        copies.filter { it.saved == null && !running.containsKey(it.id) }.forEach { copy ->
            savings.put(Saving(copy.id, SavingState.Waiting, of = copy.bytes, askedAt = clock.millis()))
        }
        start()
    }

    /** Goes on with what waits, now when the network fits, else when Android says so. */
    suspend fun start() {
        val waiting = waiting()
        if (waiting.isEmpty()) return jobs.forget()
        val wifiOnly = rule(SavingRules.WifiOnly, SavingRules.WifiOnlyAtFirst).first()
        jobs.ask(wifiOnly, waiting.sumOf { (it.of ?: 0) - it.bytes }.coerceAtLeast(0))
        if (jobs.fits(wifiOnly)) waiting.forEach { launch(it.copy) }
    }

    /** Fetches what waits. False when something still does, because the connection broke. */
    suspend fun run(): Boolean {
        waiting().forEach { launch(it.copy) }
        while (running.isNotEmpty()) running.values.toList().joinAll()
        return waiting().isEmpty()
    }

    /** The network is gone, or isn't the right one any more. */
    suspend fun pause() {
        running.values.toList().forEach { it.cancelAndJoin() }
        savings.pause()
    }

    /** Does what the reader chose for downloads, for as long as the app lives. */
    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun follow() = coroutineScope {
        launch {
            rule(SavingRules.WifiOnly, SavingRules.WifiOnlyAtFirst).drop(1).collect {
                pause()
                start()
            }
        }
        rule(SavingRules.RemoveFinished, SavingRules.RemoveFinishedAtFirst)
            .flatMapLatest { if (it) books.savedAndFinished() else flowOf(emptyList()) }
            .collectLatest { finished ->
                // Finishing a book can be undone for a moment, and one saved again after it was finished stays.
                delay(TimeToUndo)
                val done = finished.mapNotNull { (id, at) ->
                    books.copy(id)?.takeIf { File(it.saved.orEmpty()).lastModified() < at }
                }
                if (done.isNotEmpty()) remove(done)
            }
    }

    private fun rule(name: String, atFirst: Boolean) =
        settings.all().map { rows -> rows.find { it.name == name }?.value?.toBooleanStrictOrNull() ?: atFirst }
            .distinctUntilChanged()

    private suspend fun waiting() = savings.all().first().filter { it.state != SavingState.Failed }

    private fun launch(copy: Long) {
        val job = scope.launch(start = CoroutineStart.LAZY) { turns.withPermit { fetch(copy) } }
        if (running.putIfAbsent(copy, job) != null) return job.cancel()
        // Only now that it is noted: it may be over at once.
        job.invokeOnCompletion { running -= copy }
        job.start()
    }

    override suspend fun stop(copy: Long) {
        running[copy]?.cancelAndJoin()
        savings.delete(copy)
        withContext(Dispatchers.IO) {
            folder().listFiles { file -> file.name.startsWith("$copy.") && Files.Half in file.name }
                ?.forEach { it.deleteRecursively() }
        }
    }

    override suspend fun remove(copies: List<Copy>) = withContext(Dispatchers.IO) {
        copies.forEach { copy ->
            stop(copy.id)
            // Only what the app put there: a file in the reader's own folder isn't its to delete.
            val file = copy.saved?.takeUnless { it.isElsewhere() }?.let(::File) ?: return@forEach
            if (!file.startsWith(folder())) return@forEach
            file.deleteRecursively()
            books.setSaved(copy.id, null)
        }
    }

    override suspend fun here(copy: Copy): Opened = when (val opened = sources.open(copy)) {
        is Opened.Here -> opened
        is Opened.Parts if opened.parts.all { it.from is Opened.Here } -> opened
        else -> Opened.Here(files.fetch(opened, File(context.cacheDir, "books/${copy.id}.${copy.format}")).path)
    }

    private suspend fun fetch(id: Long) {
        val copy = books.copy(id)?.takeIf { it.saved == null } ?: return savings.delete(id)
        var said = 0L
        try {
            savings.update(id, SavingState.Running, said)
            val file = files.fetch(sources.open(copy), folder().resolve("$id.${copy.format}")) { bytes ->
                if (bytes - said >= Step) {
                    said = bytes
                    savings.update(id, SavingState.Running, bytes)
                }
            }
            books.setSaved(id, file.path)
            savings.delete(id)
        } catch (_: IOException) {
            // Without a connection it waits for one. Without room there is nothing to wait for.
            savings.update(id, if (folder().usableSpace < Room) SavingState.Failed else SavingState.Waiting, said)
        } catch (_: SourceProblem.Unreachable) {
            savings.update(id, SavingState.Waiting, said)
        } catch (_: SourceProblem) {
            savings.update(id, SavingState.Failed, said)
        }
    }

    private fun folder() = File(context.filesDir, "books")

    private companion object {
        const val AtOnce = 2
        const val TimeToUndo = 30_000L

        /** With less than this left on the phone, in bytes, nothing more is fetched. */
        const val Room = 50_000_000L

        /** How often the screen hears of it, in bytes. */
        const val Step = 512 * 1024L
    }
}
