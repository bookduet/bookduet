package org.bookduet.server

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.lastOrNull
import kotlinx.coroutines.launch
import org.bookduet.store.Books
import org.bookduet.store.Scored
import org.bookduet.store.Work

private const val LongestName = 500
private const val LongestCode = 40

/** The longest name of an author, a genre or a series that the server takes by itself. */
internal const val LongestTaste = 300

fun Work.bookName() = BookName(title, author, isbn, language).short()

/** The server refuses a whole question for one name that is longer than any real one. */
internal fun BookName.short(): BookName {
    fun String?.code() = this?.takeIf { it.length <= LongestCode }
    return BookName(title.take(LongestName), author.take(LongestName), isbn.code(), language.code(), key.code())
}

/**
 * Brings the scores of the books on the screen up to date, and keeps them with the books: a list shows them without a
 * connection, and can be sorted by them. A book is asked about once while the app runs.
 */
@SingleIn(AppScope::class)
@Inject
class KeptScores(private val advice: Advice, private val books: Books, scope: CoroutineScope) {
    private val asked = ConcurrentHashMap.newKeySet<Long>()
    private val waiting = Channel<Work>(Channel.UNLIMITED)

    init {
        scope.launch {
            for (first in waiting) {
                // What is scrolled into view comes one by one. Together it is one question.
                delay(Pause)
                val works = mutableListOf(first)
                while (works.size < AtOnce) works += waiting.tryReceive().getOrNull() ?: break
                update(works)
            }
        }
    }

    fun wanted(works: List<Work>) = works.forEach { if (asked.add(it.id)) waiting.trySend(it) }

    private suspend fun update(works: List<Work>) {
        val told = advice.scores(works.map { it.bookName() }).lastOrNull()?.what?.scores
        if (told == null) {
            asked -= works.map { it.id }.toSet()
            return
        }
        val new = works.zip(told).mapNotNull { (work, score) ->
            score?.takeIf { it.score != work.score || it.ratings != work.ratings }
                ?.let { Scored(work.id, it.score, it.ratings) }
        }
        if (new.isNotEmpty()) books.setScores(new)
    }

    private companion object {
        val Pause = 300.milliseconds
        const val AtOnce = 100
    }
}
