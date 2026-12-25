@file:Suppress("MagicNumber") // The numbers of the drawings.

package org.bookduet.app.world

import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.bookduet.app.World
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

/** One server for the phones of several worlds. It keeps the place of each. A phone that is offline can't ask it. */
class SharedServer {
    val places = CopyOnWriteArrayList<RemotePlace>()
    val marks = CopyOnWriteArrayList<RemoteMark>()

    @Volatile
    var finish: Finish? = null

    /** The server as the phone of a world has it connected. */
    val connected = World.Part { sources[HomeServer.Id] = Side(this) }

    private inner class Side(private val world: World) :
        Source,
        Sync {
        override val sync: Sync get() = this
        override val eachDevice = true

        private fun ask() {
            if (world.offline) throw SourceProblem.Unreachable("home.example", 1)
        }

        override fun books(): Flow<List<FoundBook>> = emptyFlow()

        override suspend fun open(copy: Copy): Opened = Opened.Here(audioFile("book.m4b").path)

        override suspend fun places(key: String) = ask().let { places.toList() }

        override suspend fun send(key: String, place: Place) {
            ask()
            places.removeAll { it.device == place.device && it.kind == place.kind }
            places += with(place) {
                RemotePlace(device, deviceName, kind, fraction, at.ifEmpty { null }, page, seenAt, chapter)
            }
        }

        override suspend fun finished(key: String) = ask().let { finish }

        override suspend fun send(key: String, finish: Finish, place: Place?) {
            ask()
            this@SharedServer.finish = finish
        }

        override suspend fun marks(key: String) = ask().let { marks.toList() }

        override suspend fun send(key: String, mark: Mark) {
            ask()
            marks.removeAll { it.id == mark.id }
            marks += RemoteMark(mark.id, mark.copy(copy = null), mark.changedAt)
        }
    }
}
