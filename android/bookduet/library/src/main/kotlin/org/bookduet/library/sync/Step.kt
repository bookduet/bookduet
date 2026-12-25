package org.bookduet.library.sync

import org.bookduet.sources.RemoteMark
import org.bookduet.store.Exchanged
import org.bookduet.store.Mark

/** What is to be done about one mark that this phone, a server, or both have. */
internal sealed interface Step {
    /** Both say the same. */
    data object Agreed : Step

    /** The server has to hear of this phone's mark, also of one that is gone. */
    data object Send : Step

    /** This phone takes [mark] for its own. */
    data class Take(val mark: Mark) : Step

    /** Both have changed it: [mark] is what comes of it, for the phone and the server. */
    data class Join(val mark: Mark) : Step
}

/** What a reader can change about a mark. Compared instead of the time, which two clocks tell differently. */
internal fun Mark.inShort(): String = if (deleted) "gone" else "$colour ${note.orEmpty()}"

/**
 * [mine] on this phone and [there] on the server, after they last [agreed]. Of two changes the later one counts, but a
 * note that the other reader's device wrote and this one never showed isn't lost: it is kept below the later one.
 * [namesGone] as in [org.bookduet.sources.Sync.namesGone].
 */
internal fun stepFor(
    mine: Mark?,
    there: RemoteMark?,
    agreed: Exchanged?,
    now: Long,
    namesGone: Boolean = false
): Step {
    val alive = there?.takeUnless { it.mark.deleted }
    if (mine == null) return alive?.let { Step.Take(it.mark.copy(sent = false)) } ?: Step.Agreed
    val changedHere = agreed == null || agreed.here != mine.inShort()
    return when {
        // It would have said that this one is gone. The file it was in may be.
        there == null && namesGone && !mine.deleted -> sendIf(changedHere)
        alive == null -> goneThere(mine, there, agreed, changedHere, now)
        mine.deleted -> goneHere(mine, alive, agreed, changedHere)
        else -> inBoth(mine, alive, agreed, changedHere, now)
    }
}

private fun inBoth(mine: Mark, there: RemoteMark, agreed: Exchanged?, changedHere: Boolean, now: Long): Step {
    // What came of the mark that was sent last wasn't looked at. Without a note it may be all the server keeps of it.
    val isUnseen = !changedHere && agreed?.there == null && there.mark.note.isNullOrBlank()
    val changedThere = !isUnseen && agreed?.there != there.mark.inShort()
    val (later, earlier) = if (there.changedAt > mine.changedAt) there.mark to mine else mine to there.mark
    return when {
        !changedHere && !changedThere || mine.inShort() == there.mark.inShort() -> Step.Agreed
        !changedThere -> Step.Send
        !changedHere -> Step.Take(mine.with(there))
        else -> Step.Join(
            mine.copy(note = both(later.note, earlier.note), colour = later.colour, changedAt = now, sent = false)
        )
    }
}

private fun goneHere(mine: Mark, there: RemoteMark, agreed: Exchanged?, changedHere: Boolean): Step {
    // It had gone from the server too: this is a new one at the same place.
    val isNew = !changedHere && agreed?.there == null
    val isUnseen = agreed?.there != there.mark.inShort() &&
        !there.mark.note.isNullOrBlank() && there.mark.note != mine.note
    // Only what this reader saw is thrown away.
    return if (isNew || isUnseen) Step.Take(mine.with(there)) else Step.Send
}

private fun goneThere(mine: Mark, there: RemoteMark?, agreed: Exchanged?, changedHere: Boolean, now: Long): Step {
    // A server that never showed it may not keep such marks at all: that it has none says nothing.
    val wasThere = agreed?.there != null
    val gone = when {
        there != null && agreed == null -> there.changedAt > mine.changedAt
        else -> wasThere && !changedHere
    }
    return when {
        mine.deleted -> if (agreed == null || wasThere || there != null) Step.Agreed else sendIf(changedHere)
        gone -> Step.Take(mine.copy(deleted = true, changedAt = now, sent = false))
        else -> sendIf(changedHere)
    }
}

private fun sendIf(changed: Boolean) = if (changed) Step.Send else Step.Agreed

private fun Mark.with(there: RemoteMark) = copy(
    note = there.mark.note,
    colour = there.mark.colour,
    deleted = false,
    changedAt = there.changedAt,
    sent = false
)

private fun both(later: String?, earlier: String?): String? = when {
    earlier.isNullOrBlank() || later != null && earlier in later -> later
    later.isNullOrBlank() || later in earlier -> earlier
    else -> "$later\n\n$earlier"
}
