package org.bookduet.library.sync

import java.time.Clock
import org.bookduet.library.Progress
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
 */
internal fun finishStep(mine: Reading?, there: Finish?, agreed: Exchanged?): FinishStep {
    val here = mine?.finishedAt != null
    val isThere = there?.at != null
    val said = mine?.finishSaidAt?.takeIf { agreed?.here != here.inShort() }
    val isNews = when {
        here == isThere -> return FinishStep.Nothing
        said != null -> if (there == null || there.saidAt <= said) return FinishStep.Send else true
        agreed != null -> agreed.there != isThere.inShort()
        // A book that is being read here isn't finished because it once was.
        else -> there != null && isThere && there.saidAt >= (mine?.openedAt ?: 0)
    }
    return if (isNews) FinishStep.Take else FinishStep.Nothing
}

private fun Boolean.inShort() = if (this) "finished" else "not"

/** Whether the work of an [Exchange] is finished, both ways. Comes after the places, which may move by it. */
internal class FinishExchange(
    private val work: Long,
    private val server: Server,
    private val rows: Exchanges,
    private val clock: Clock,
    private val agreed: Agreed,
    private val places: PlacesExchange
) {
    private val what = "$work finished"

    /** [before] are the places as this phone knew them until now. False when the server wouldn't have it. */
    suspend fun run(before: List<Place>): Boolean {
        val mine = rows.reading(work)
        val there = server.sync.finished(server.key)?.run { Finish(at?.here(), saidAt.here()) }
        val step = finishStep(mine, there, agreed[what])
        when {
            step == FinishStep.Send && mine != null -> return tell(mine)
            step == FinishStep.Take && (there != null || isForgotten(mine, before)) ->
                if (!take(mine, there)) return true
        }
        agreed.note(what, (rows.reading(work)?.finishedAt != null).inShort(), (there?.at != null).inShort())
        return true
    }

    /** No book is finished in the future. */
    private fun Long.here() = minOf(this - server.ahead(), clock.millis())

    private fun Long.there() = minOf(this, clock.millis()) + server.ahead()

    /**
     * Whether the reader has taken it back that the book is finished, where the server only says that it isn't. Most
     * servers say so too when somebody begins to read it again. For the reader it was finished all the same, on that
     * day. Ours would say more, unless it has lost what it knew.
     */
    private suspend fun isForgotten(mine: Reading?, before: List<Place>): Boolean {
        val isAnew = (mine?.openedAt ?: 0) > (mine?.finishedAt ?: 0) + SoonAfter
        if (server.sync.eachDevice || isAnew) return false
        val far = before.map { it.fraction }.filter { it < 1 }.maxOrNull() ?: return true
        val now = server.sync.places(server.key).maxOfOrNull { it.fraction } ?: return true
        return now >= far - Progress.SamePage
    }

    /** False when the reader has said something meanwhile. */
    private suspend fun take(mine: Reading?, there: Finish?): Boolean {
        val at = there?.at
        val old = mine ?: Reading(work)
        val here = rows.places(work).filter { it.device == Place.ThisDevice }.maxByOrNull { it.seenAt }
        val new = if (at != null) old.finished(at, clock) else old.openedAgain(here?.fraction)
        // The other servers may not know it.
        return rows.replace(mine, new.copy(finishSaidAt = there?.saidAt ?: clock.millis()))
    }

    private suspend fun tell(mine: Reading): Boolean {
        val finish = Finish(mine.finishedAt?.there(), (mine.finishSaidAt ?: clock.millis()).there())
        try {
            server.sync.send(server.key, finish, places.lastBeforeEnd())
        } catch (_: SourceProblem.Broken) {
            return false
        }
        val isFinished = (mine.finishedAt != null).inShort()
        agreed.note(what, isFinished, isFinished)
        places.movedByMe()
        return true
    }

    private companion object {
        /** The page may be laid out once more, or the voice say where it stopped. In milliseconds. */
        const val SoonAfter = 60_000L
    }
}
