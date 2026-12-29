package org.bookduet.player

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import org.bookduet.library.DownloadChoices
import org.bookduet.library.Narrated.State
import org.bookduet.library.Settings
import org.bookduet.library.Shelf
import org.bookduet.player.Bringing.Task
import org.bookduet.sources.SavingJobs

/** Brings to the phone what a server has read ahead, a chapter as soon as it is made. */
@SingleIn(AppScope::class)
@Inject
class MadeBooks internal constructor(
    private val shelf: Shelf,
    private val looked: LookedAt,
    private val sentences: SavedSentences,
    private val bringing: Bringing,
    private val ahead: BooksAhead,
    private val settings: Settings,
    private val network: SavingJobs,
    private val jobs: BringingJobs
) {
    /** How far the server is with it. What is ready and wanted here is brought on the way, each chapter once. */
    internal fun of(narrating: Narrating, read: LookedAt.Read, isThere: Boolean): Flow<BooksAhead.Told> = flow {
        val tried = mutableSetOf<ChapterOf>()
        ahead.of(narrating, read.text, isThere).collect { told ->
            if (isThere && fits()) {
                val fresh = ready(narrating, read, told).filter { it.chapter !in tried }
                fresh.filter { bring(it, read) }.forEach { tried += it.chapter }
            }
            emit(told)
        }
    }

    /** Has the server read [read]. Those [chapters] come here as they are made, also while the app is closed. */
    internal suspend fun make(narrating: Narrating, read: LookedAt.Read, atNight: Boolean, chapters: List<ChapterOf>) {
        val book = shelf.book(narrating.work).first()?.work ?: return
        ahead.make(narrating, book.title, book.author, read.text, atNight)
        forget(narrating)
        val wishes = sentences.of(narrating).wishes
        val later = chapters - wishes.now().toSet()
        if (later.isEmpty()) return
        later.forEach { wishes.add(it, onceMade = true) }
        val wifiOnly = settings.of(DownloadChoices.wifiOnly).first()
        jobs.plan(narrating.source, narrating.work, narrating.voice, wifiOnly)
    }

    internal suspend fun stop(narrating: Narrating, read: LookedAt.Read) {
        ahead.stop(narrating, read.text)
        forget(narrating)
    }

    private fun forget(narrating: Narrating) {
        val wishes = sentences.of(narrating).wishes
        wishes.onceMade().forEach { chapter ->
            wishes.remove(chapter)
            bringing.stop { it == Task(narrating, chapter) }
        }
    }

    /** Brings what is ready while nobody looks. False when something is still to come. */
    internal suspend fun bring(narrating: Narrating): Boolean {
        val wishes = sentences.of(narrating).wishes
        val book = shelf.book(narrating.work).first() ?: return true
        val (here, gone) = wishes.onceMade().partition { chapter -> book.copies.any { it.id == chapter.copy } }
        gone.forEach(wishes::remove)
        if (fits()) {
            here.map { it.copy }.distinct().mapNotNull { looked.copyOf(book, it) }.forEach { bring(narrating, it) }
        }
        return wishes.onceMade().isEmpty()
    }

    private suspend fun bring(narrating: Narrating, read: LookedAt.Read) {
        val told = ahead.now(narrating, read.text) ?: return
        val tasks = ready(narrating, read, told)
        await(narrating, tasks, tasks.filter { bring(it, read) })
        // The rest never comes: it was stopped on another device, or the server can't say a sentence of it.
        if (!told.goesOn && fits() && ahead.now(narrating, read.text)?.goesOn == false) {
            val wishes = sentences.of(narrating).wishes
            val failed = bringing.states.value.filterValues { it == State.Failed }.keys
            wishes.onceMade().filter { it.copy == read.copy.id }.map { Task(narrating, it) }
                .filter { it !in tasks || it in failed }.forEach { wishes.remove(it.chapter) }
        }
    }

    /** Until all [tasks] are over. [own] end with this, except those that the reader has asked for meanwhile. */
    private suspend fun await(narrating: Narrating, tasks: List<Task>, own: List<Task>) {
        var isOver = false
        try {
            bringing.states.first { all -> tasks.none { all[it] == State.Waiting || all[it] is State.Coming } }
            isOver = true
        } finally {
            // Android has ended it, perhaps as there is no Wi-Fi any more.
            val asked = if (isOver) emptyList() else sentences.of(narrating).wishes.now()
            if (!isOver) bringing.stop { it in own && it.chapter !in asked }
        }
    }

    private fun ready(narrating: Narrating, read: LookedAt.Read, told: BooksAhead.Told): List<Task> =
        sentences.of(narrating).wishes.onceMade()
            .filter { it.copy == read.copy.id && told.made.getOrNull(it.number) == 1.0 }.map { Task(narrating, it) }

    private fun bring(task: Task, read: LookedAt.Read): Boolean =
        bringing.bring(task, read.text.chapters[task.chapter.number]) {
            fits() || task.chapter in sentences.of(task.narrating).wishes.now()
        }

    private suspend fun fits() = network.fits(settings.of(DownloadChoices.wifiOnly).first())
}
