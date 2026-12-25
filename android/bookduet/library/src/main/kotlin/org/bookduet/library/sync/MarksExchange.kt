package org.bookduet.library.sync

import java.time.Clock
import java.util.UUID
import org.bookduet.sources.RemoteMark
import org.bookduet.sources.SourceProblem
import org.bookduet.store.Exchanges
import org.bookduet.store.Mark
import org.bookduet.store.PlaceKind

/** The marks of an [Exchange], both ways. */
internal class MarksExchange(
    private val work: Long,
    private val server: Server,
    private val rows: Exchanges,
    private val clock: Clock,
    private val agreed: Agreed
) {
    /** What was sent now, in short. */
    private val news = mutableMapOf<String, String>()

    /** False when the server wouldn't have something it should. */
    suspend fun run(): Boolean {
        val problems = pairs(rows.marks(work), server.sync.marks(server.key)).count { (mine, there) ->
            !settle(mine, there)
        }
        if (news.isEmpty()) return problems == 0
        // The server gives what is new there an id, and may write it in its own way.
        val sent = rows.marks(work).filter { it.id in news && !it.deleted }
        if (sent.isNotEmpty()) pairs(sent, server.sync.marks(server.key)).forEach { (mark, there) ->
            if (mark != null &&
                there != null
            ) agreed.note(mark.id, news.getValue(mark.id), there.mark.inShort(), there.id)
        }
        return problems == 0
    }

    /** Which of the two lists are the same mark: by the server's id, by ours, or because they are at one place. */
    private fun pairs(mine: List<Mark>, there: List<RemoteMark>): List<Pair<Mark?, RemoteMark?>> {
        val left = there.toMutableList()
        fun take(which: (RemoteMark) -> Boolean) = left.find(which)?.also(left::remove)
        // Those that are alive choose first: a new mark may be where an old one was thrown away.
        val sorted = mine.sortedBy { it.deleted }
        val byId = sorted.associateWith { mark -> take { it.id == (agreed[mark.id]?.id ?: mark.id) } }
        return sorted.map { mark -> mark to (byId[mark] ?: take { it.mark.isAtPlaceOf(mark) }) } +
            left.map { null to it }
    }

    private fun Mark.isAtPlaceOf(other: Mark) =
        at.isNotEmpty() && spot() == other.spot() && kind == other.kind && inAudio == other.inAudio

    /** Some servers know only the second in a recording. */
    private fun Mark.spot() = if (inAudio) at.toLongOrNull()?.div(Second)?.toString() ?: at else at

    /** False when the server didn't take it. */
    private suspend fun settle(mine: Mark?, there: RemoteMark?): Boolean {
        if (mine != null && !server.takes(mine)) return true
        val known = mine?.let { agreed[it.id] }
        val seen = there?.let { it.copy(changedAt = it.changedAt - server.ahead()) }
        val step = stepFor(mine, seen, known, clock.millis(), server.sync.namesGone)
        val now = write(step, mine, there) ?: return true
        val isNews = step == Step.Send || step is Step.Join
        if (isNews && !tell(now, there?.id)) return false
        // What was sent is looked at again: until then the server's own word for it isn't known.
        val stays = there?.takeUnless { now.deleted || isNews }
        agreed.note(now.id, now.inShort(), stays?.mark?.inShort(), stays?.id)
        return true
    }

    /** The mark as it is here after [step]. Null when the reader changed it in the meantime. */
    private suspend fun write(step: Step, mine: Mark?, there: RemoteMark?): Mark? = when (step) {
        Step.Agreed, Step.Send -> mine
        is Step.Take ->
            if (mine == null) add(step.mark.here(checkNotNull(there))) else step.mark.takeIf { rows.replace(mine, it) }
        is Step.Join -> step.mark.takeIf { rows.replace(mine, it) }
    }

    /** The server that was at this address before may have given its number to another mark. */
    private suspend fun add(mark: Mark): Mark? = listOf(mark, mark.copy(id = "${UUID.randomUUID()}"))
        .firstOrNull { rows.replace(null, it) }

    private suspend fun tell(mark: Mark, id: String?): Boolean {
        news[mark.id] = mark.inShort()
        return try {
            server.sync.send(server.key, mark.copy(id = id ?: mark.id, changedAt = mark.changedAt + server.ahead()))
            true
        } catch (_: SourceProblem.Broken) {
            false
        }
    }

    /** A mark made elsewhere, as this phone keeps it. */
    private fun Mark.here(there: RemoteMark): Mark {
        val kind = if (inAudio) PlaceKind.Audio else PlaceKind.Text
        // Two servers may number their marks alike.
        val own = if (Uuid.matches(there.id)) there.id else "${server.source} ${there.id}"
        return copy(
            id = own,
            work = this@MarksExchange.work,
            changedAt = there.changedAt,
            copy = server.copyOf(at, kind)
        )
            .let { if (inAudio) it.copy(fraction = server.fractionOf(at) ?: fraction) else it }
    }

    private companion object {
        const val Second = 1_000
        val Uuid = Regex("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")
    }
}
