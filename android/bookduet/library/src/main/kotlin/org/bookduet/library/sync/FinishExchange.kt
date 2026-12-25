package org.bookduet.library.sync

import java.time.Clock
import org.bookduet.library.finished
import org.bookduet.library.openedAgain
import org.bookduet.sources.Finish
import org.bookduet.sources.SourceProblem
import org.bookduet.store.Exchanged
import org.bookduet.store.Exchanges
import org.bookduet.store.Place
import org.bookduet.store.Reading

/** What is to be done when the phone and a server don't agree whether a book is finished. */
internal enum class FinishStep { Nothing, Send, Take }

/**
 * [mine] on this phone and [there] on the server, after they last [agreed]. What the reader said last counts. That they
 * don't agree is no news by itself: the phone may know from a history that the book was read long ago.
 *
 * Only our own server says that a book was opened again. Of the others one hears no more than that it isn't finished,
 * also when somebody begins to read it anew: for the reader it was finished all the same, on that day.
 */
internal fun finishStep(mine: Reading?, there: Finish?, agreed: Exchanged?): FinishStep {
    val isThere = there?.at != null
    val said = mine?.finishSaidAt?.takeIf { "$it" != agreed?.here }
    val isNews = when {
        (mine?.finishedAt != null) == isThere -> return FinishStep.Nothing
        said != null -> if (there == null || there.saidAt <= said) return FinishStep.Send else true
        there == null -> false
        agreed != null -> agreed.there != isThere.inShort()
        // A book that is being read here isn't finished because it once was.
        else -> isThere && there.saidAt >= (mine?.openedAt ?: 0)
    }
    return if (isNews) FinishStep.Take else FinishStep.Nothing
}

private fun Boolean.inShort() = if (this) "finished" else "not"

/** What a server and this phone agree on about [work]: when the reader's last word on it was, and what is there. */
internal fun finishOf(work: Long) = "$work finished"

/**
 * Whether [place] still belongs to the end of the book that the server has as finished: the page is turned back once
 * more, or the voice says where it stopped. Told of it, the server would take the book for one that is read again.
 */
internal fun Exchanged.isEndedAt(place: Place): Boolean {
    val said = here.toLongOrNull() ?: return false
    return there == true.inShort() && place.seenAt in said..said + SoonAfter
}

/** How long after the end a place still belongs to it. In milliseconds. */
internal const val SoonAfter = 60_000L

/** Whether the work of an [Exchange] is finished, both ways. Comes after the places, which may move by it. */
internal class FinishExchange(
    private val work: Long,
    private val server: Server,
    private val rows: Exchanges,
    private val clock: Clock,
    private val agreed: Agreed,
    private val places: PlacesExchange
) {
    private val what = finishOf(work)

    /** False when the server wouldn't have it. */
    suspend fun run(): Boolean {
        val mine = rows.reading(work)
        val there = server.sync.finished(server.key)?.run { Finish(at?.here(), saidAt.here()) }
        val step = finishStep(mine, there, agreed[what])
        if (step == FinishStep.Send && mine != null && !isReadAgain(mine)) return tell(mine)
        val taken = there?.takeIf { step == FinishStep.Take }
        if (taken != null && !take(mine, taken)) return true
        note(taken?.saidAt ?: mine?.finishSaidAt, isThere = there?.at != null)
        return true
    }

    /** A server that hears of an earlier finish only now would end the reading that has begun since. */
    private suspend fun isReadAgain(mine: Reading): Boolean {
        val finishedAt = mine.finishedAt ?: return false
        return places.goesOnAfter(mine.finishSaidAt ?: finishedAt, isAtItsEnd = mine.fraction >= 1)
    }

    private suspend fun note(said: Long?, isThere: Boolean) =
        agreed.note(what, said?.toString() ?: agreed[what]?.here.orEmpty(), isThere.inShort())

    /** No book is finished in the future. */
    private fun Long.here() = minOf(this - server.ahead(), clock.millis())

    private fun Long.there() = minOf(this, clock.millis()) + server.ahead()

    /** False when the reader has said something meanwhile. */
    private suspend fun take(mine: Reading?, there: Finish): Boolean {
        val at = there.at
        val old = mine ?: Reading(work)
        val here = rows.places(work).filter { it.device == Place.ThisDevice }.maxByOrNull { it.seenAt }
        val new = if (at != null) old.finished(at, clock) else old.openedAgain(here?.fraction)
        // The other servers may not know it.
        return rows.replace(mine, new.copy(finishSaidAt = there.saidAt))
    }

    private suspend fun tell(mine: Reading): Boolean {
        val finish = Finish(mine.finishedAt?.there(), (mine.finishSaidAt ?: clock.millis()).there())
        try {
            server.sync.send(server.key, finish, places.lastBeforeEnd())
        } catch (_: SourceProblem.Broken) {
            return false
        }
        note(mine.finishSaidAt, isThere = mine.finishedAt != null)
        places.movedByMe()
        return true
    }
}
