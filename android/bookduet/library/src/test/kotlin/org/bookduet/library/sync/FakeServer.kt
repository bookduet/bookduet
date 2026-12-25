package org.bookduet.library.sync

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.bookduet.sources.Finish
import org.bookduet.sources.Opened
import org.bookduet.sources.RemoteMark
import org.bookduet.sources.RemotePlace
import org.bookduet.sources.Source
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.Sync
import org.bookduet.store.Copy
import org.bookduet.store.FoundBook
import org.bookduet.store.Mark
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.bookduet.store.Sitting

/**
 * A server that keeps places, notes and reading time. With [eachDevice] it is like Calibre and our own; without it is
 * like most: it has one place in the text and one in the recording, and doesn't say whose they are.
 */
class FakeServer(override val eachDevice: Boolean = false) :
    Source,
    Sync {
    override val time = true
    override val sync: Sync get() = this

    val places = mutableListOf<RemotePlace>()
    val marks = mutableListOf<RemoteMark>()
    val sittings = mutableListOf<Sitting>()
    var finish: Finish? = null

    /** Everything it was sent, for a test that nothing comes twice. */
    val sent = mutableListOf<String>()

    /** Runs before each thing it is sent: a test cuts the line there, or lets another device in. */
    var before: () -> Unit = {}
    var offline = false

    /** Runs when it is asked whether the book is finished. */
    var asking: () -> Unit = {}

    /** Goes offline after so many more things it was sent: the line is cut before it can be looked at again. */
    var offlineAfter: Int? = null

    /**
     * The words of the text that are read aloud at each part of the recording. A place in a text without its exact word
     * moves nothing along: the server can't tell which sentence it is.
     */
    var aligned = false

    /** Audiobookshelf knows a bookmark in a recording by its second alone, and names it by that. */
    var wholeSeconds = false

    /** Komga and Kavita have one place for both: a finished book is at its last page, wherever the reader was. */
    var endIsFinished = false

    /** Audiobookshelf and Calibre have no room for a note with a bookmark. */
    var keepsNotes = true

    /** Kavita has only the start of the page or of the file that a place is in. */
    var isCoarse = false

    /** BookOrbit and Kavita date a place by when they were told of it, not by when it was made. */
    var hearsAt: (() -> Long)? = null

    /** What it does with a time: its own clock is not the phone's. */
    var ahead = 0L
    private var number = 0

    private fun answer() {
        if (offline) throw SourceProblem.Unreachable("home", 1)
    }

    private fun cut() {
        offlineAfter = offlineAfter?.minus(1)
        if (offlineAfter == 0) offline = true
    }

    override fun books(): Flow<List<FoundBook>> = emptyFlow()

    override suspend fun open(copy: Copy): Opened = throw SourceProblem.NotFound()

    override suspend fun together(key: String) = aligned.also { answer() }

    override suspend fun places(key: String): List<RemotePlace> {
        answer()
        return places.toList()
    }

    override suspend fun send(key: String, place: Place) {
        before()
        answer()
        sent += "${place.kind} ${place.fraction} ${place.at}".trim()
        val whose = if (eachDevice) place.device else "server"
        val name = place.deviceName.takeIf { eachDevice }
        val at = hearsAt?.invoke() ?: place.seenAt
        val told = with(place) { RemotePlace(whose, name, kind, fraction, this.at.ifEmpty { null }, null, at) }
        put(if (isCoarse) told.copy(fraction = place.fraction - Within, at = null) else told)
        cut()
        // Only our own server is told apart from the place that a book is finished. Elsewhere it is begun anew.
        if (!eachDevice && place.fraction < 1) finish = null
        if (!aligned) return
        // As the text and the recording run side by side: a word for each minute.
        when (place.kind) {
            PlaceKind.Audio -> put(
                told.copy(
                    name = null,
                    kind = PlaceKind.Text,
                    fraction = place.fraction - Shift,
                    at = wordAt(place.at.toLong())
                )
            )
            PlaceKind.Text -> told.at?.let {
                put(
                    told.copy(
                        name = null,
                        kind = PlaceKind.Audio,
                        fraction = place.fraction + Shift,
                        at = "${timeOf(it)}"
                    )
                )
            }
        }
    }

    fun put(place: RemotePlace) {
        places.removeAll { it.device == place.device && it.kind == place.kind }
        places += place
    }

    override suspend fun finished(key: String): Finish? {
        answer()
        asking()
        return finish
    }

    override suspend fun send(key: String, finish: Finish, place: Place?) {
        before()
        answer()
        sent += if (finish.at == null) "opened again" else "finished"
        if (eachDevice) {
            if (finish.saidAt > (this.finish?.saidAt ?: 0)) this.finish = finish
            return
        }
        this.finish = finish.takeIf { it.at != null }
        if (!endIsFinished) return
        val at = if (finish.at == null) place?.fraction ?: 0.0 else 1.0
        put(RemotePlace("server", null, PlaceKind.Text, at, null, null, finish.saidAt))
    }

    override suspend fun marks(key: String): List<RemoteMark> {
        answer()
        return marks.toList()
    }

    override suspend fun send(key: String, mark: Mark) {
        before()
        answer()
        cut()
        sent += "mark ${mark.text} ${if (mark.deleted) "gone" else mark.note}"
        val at = if (wholeSeconds && mark.inAudio) "${mark.at.toLong() / Second * Second}" else mark.at
        val known = marks.find { it.id == mark.id || it.mark.at == at }
        marks.remove(known)
        if (mark.deleted) return
        // It numbers them itself.
        val id = known?.id ?: "${++number}"
        val kept = mark.copy(id = id, work = 0, at = at, note = mark.note.takeIf { keepsNotes }, copy = null)
        marks += RemoteMark(id, kept, mark.changedAt)
    }

    override suspend fun send(key: String, sitting: Sitting) {
        before()
        answer()
        sent += "time ${sitting.id}"
        sittings += sitting
    }

    companion object {
        /** The recording begins with a word of the publisher. */
        const val Shift = 0.02
        private const val Second = 1_000
        private const val Within = 0.003

        fun wordAt(millis: Long) = "epubcfi(/6/4!/$millis)"

        fun timeOf(word: String) = word.substringAfterLast('/').dropLast(1).toLong()
    }
}
