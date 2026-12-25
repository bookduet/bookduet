package org.bookduet.library.sync

import java.time.Clock
import org.bookduet.sources.SourceProblem
import org.bookduet.store.Exchanged
import org.bookduet.store.Exchanges
import org.bookduet.store.Sitting

/** One work with one [server]: first what is there, then what is here. All of it may throw [SourceProblem]. */
internal class Exchange(
    private val work: Long,
    private val server: Server,
    private val phone: ThisPhone,
    private val rows: Exchanges,
    private val clock: Clock
) {
    /** False when the server wouldn't have something it should. */
    suspend fun run(sittings: List<Sitting>): Boolean {
        val agreed = Agreed(work, server.id, rows).also { it.read() }
        val rest = !server.keepsPlaces || placesAndMarks(agreed)
        return (!server.keepsTime || sittings(sittings, agreed)) && rest
    }

    private suspend fun placesAndMarks(agreed: Agreed): Boolean {
        val before = rows.places(work)
        val places = PlacesExchange(work, server, phone, rows, clock, agreed).also { it.run() }
        val finish = FinishExchange(work, server, rows, clock, agreed, places).run(before)
        return MarksExchange(work, server, rows, clock, agreed).run() && finish
    }

    private suspend fun sittings(sittings: List<Sitting>, agreed: Agreed): Boolean = sittings.count { sitting ->
        if (agreed[sitting.id] != null || !server.has(sitting.kind) || sitting.millis < Second) return@count false
        try {
            server.sync.send(
                server.key,
                sitting.copy(startedAt = sitting.startedAt + server.ahead(), endedAt = sitting.endedAt + server.ahead())
            )
        } catch (_: SourceProblem.Broken) {
            return@count true
        }
        agreed.note(sitting.id, "")
        false
    } == 0

    private companion object {
        const val Second = 1_000
    }
}

/**
 * What this phone and one server last agreed on. Each thing that is taken there is noted at once, so that it isn't
 * sent again when the app ends in the middle.
 */
internal class Agreed(private val work: Long, private val server: String, private val rows: Exchanges) {
    private var known = emptyMap<String, Exchanged>()

    suspend fun read() {
        known = rows.with(server, work).associateBy { it.what }
    }

    operator fun get(what: String): Exchanged? = known[what]

    suspend fun note(what: String, here: String, there: String? = null, id: String? = null) {
        val new = Exchanged(server, what, work, here, there, id)
        if (known[what] == new) return
        rows.put(new)
        known = known + (what to new)
    }
}
