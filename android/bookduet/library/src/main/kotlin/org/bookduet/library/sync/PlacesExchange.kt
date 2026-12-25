package org.bookduet.library.sync

import java.time.Clock
import kotlin.math.abs
import org.bookduet.library.Progress
import org.bookduet.sources.RemotePlace
import org.bookduet.store.Exchanges
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind

/** The places of an [Exchange], both ways. */
@Suppress("TooManyFunctions") // What is asked of a place is said in words.
internal class PlacesExchange(
    private val work: Long,
    private val server: Server,
    private val phone: ThisPhone,
    private val rows: Exchanges,
    private val clock: Clock,
    private val agreed: Agreed
) {
    /** The places on the server, as they were last seen here. */
    private var last = emptyList<RemotePlace>()

    /** Those of them that others had left there before this phone told its own. */
    private var ofOthers = emptyList<RemotePlace>()

    suspend fun run() {
        last = server.sync.places(server.key)
        ofOthers = last.filterNot { isOwn(it) || isUnseen(it) }
        val there = last.filter { it.device != phone.id && it.device != Place.ThisDevice }
        learn(there.filterNot(::isOwn))
        val mine = rows.places(work).filter { it.device == Place.ThisDevice }
        val together = mine.isNotEmpty() && server.has(PlaceKind.Text) && server.has(PlaceKind.Audio) &&
            server.sync.together(server.key)
        val send = toTell(mine, together).filter { agreed[whatOf(it.kind)]?.here != it.inShort() }
            // A server with room for one place keeps the one that was made last.
            .filterNot { !server.sync.eachDevice && (there.isAfter(it) || isAtItsEnd(it)) }
        if (send.isEmpty()) return
        // Our own server takes both places as one word of this device; elsewhere each goes by itself.
        (if (server.sync.eachDevice) listOf(send) else send.map(::listOf)).forEach { some ->
            val told = some.mapNotNull { place -> server.place(place)?.let(::signed) }
            if (told.isNotEmpty()) server.sync.send(server.key, told)
            some.forEach { agreed.note(whatOf(it.kind), it.inShort()) }
        }
        if (!server.sync.eachDevice) lookBack(send, there, mine.takeIf { together })
    }

    /** What the other devices should hear. A place that only follows the voice says nothing the voice doesn't. */
    private fun toTell(mine: List<Place>, together: Boolean): List<Place> {
        val heard = mine.find { it.kind == PlaceKind.Audio }
        // Milliseconds of a voice made by a machine mean nothing to anyone else: its text is told.
        val real = mine.filter { it.kind == PlaceKind.Text || it.copy != null }
        val follows = { place: Place ->
            place.kind == PlaceKind.Text && place.at.isEmpty() && heard?.copy != null && place.seenAt <= heard.seenAt
        }
        return when {
            together -> listOfNotNull(real.filterNot(follows).maxByOrNull { it.seenAt })
            server.sync.eachDevice -> real.filterNot(follows)
            else -> real
        }
    }

    /** The phone's clock may have been ahead when it was made, and right now. */
    private fun signed(place: Place) = place.copy(
        device = phone.id,
        deviceName = phone.name,
        seenAt = minOf(place.seenAt, clock.millis()) + server.ahead()
    )

    private fun List<RemotePlace>.isAfter(mine: Place): Boolean = any {
        val seenAt = it.seenAt - server.ahead()
        it.kind == mine.kind && !isOwn(it) && seenAt > mine.seenAt && !isInFuture(seenAt)
    }

    /** What is dated in the future was made by a wrong clock: nobody knows when, and it is in nobody's way. */
    private fun isInFuture(seenAt: Long) = seenAt >= clock.millis() + WrongClock

    private fun isAtItsEnd(mine: Place): Boolean = agreed[finishOf(work)]?.isEndedAt(mine) == true

    /** What the server got from here last, or what it made of that. It doesn't say whose a place is. */
    private fun isOwn(there: RemotePlace): Boolean {
        val last = agreed[whatOf(there.kind)]?.takeUnless { server.sync.eachDevice } ?: return false
        return last.there == there.inShort() || last.here == "${there.fraction} ${there.at.orEmpty()}"
    }

    /** Something was sent, but the line was cut before the server showed what it made of it. */
    private fun isUnseen(there: RemotePlace) =
        agreed[whatOf(there.kind)]?.let { it.here.isNotEmpty() && it.there == null } == true

    /**
     * Another of the reader's phones tells its place to its source and to our server. The source doesn't say whose the
     * place is, our server does: then it is no other device's.
     */
    private suspend fun learn(there: List<RemotePlace>) {
        val named = rows.places(work).filter { it.deviceName != null || it.device == Place.ThisDevice }
        val whose = there.associateWith { one ->
            named.find { one.name == null && it.device != one.device && it.isTwinOf(one) }
        }
        there.forEach { one ->
            val twin = whose[one]
            val led = there.find { it.device == one.device && it.kind != one.kind }
                ?.takeIf { abs(it.seenAt - one.seenAt) < AtOnce }?.let(whose::get)
            if (twin != null || led != null) rows.forget(work, one.device, one.kind)
            when {
                twin != null -> Unit
                // The source has worked it out from what that phone told.
                led == null -> keep(one, one.device, one.name)
                led.device != Place.ThisDevice -> keep(one, led.device, led.deviceName)
            }
        }
    }

    private fun Place.isTwinOf(there: RemotePlace) =
        kind == there.kind && abs(fraction - there.fraction) < Progress.SamePage

    private suspend fun keep(there: RemotePlace, device: String, name: String?) {
        val before = rows.places(work).find { it.device == device && it.kind == there.kind }
        val new = Place(
            work,
            device,
            there.kind,
            there.fraction,
            there.at.orEmpty(),
            there.page,
            there.chapter,
            name ?: before?.deviceName,
            // No place lies in the future.
            minOf(there.seenAt - server.ahead(), clock.millis()),
            sent = true,
            copy = server.copyOf(there)
        ).let { it.copy(answered = before?.answered == true && it.isStill(before)) }
        // Another server may know of a later one of the same device.
        if (before == null || new.seenAt >= before.seenAt) rows.replace(before, new)
    }

    /** The server may count the same place a little differently, but not one of which it knows only how far it is. */
    private fun Place.isStill(before: Place) = at == before.at && (at.isNotEmpty() || fraction == before.fraction)

    /** What has become of the places just sent. The server may have put them in words of its own. */
    private suspend fun lookBack(sent: List<Place>, before: List<RemotePlace>, together: List<Place>?) {
        val after = server.sync.places(server.key).also { last = it }
        val (taken, refused) = sent.partition { mine ->
            val there = after.find { it.kind == mine.kind } ?: return@partition true
            abs(there.fraction - mine.fraction) < Progress.SamePage ||
                there.fraction < mine.fraction + Coarse && before.none { it.inShort() == there.inShort() }
        }
        taken.forEach { mine ->
            agreed.note(whatOf(mine.kind), mine.inShort(), after.find { it.kind == mine.kind }?.inShort())
        }
        refused.forEach { agreed.note(whatOf(it.kind), "") }
        val led = taken.singleOrNull() ?: return
        val followed = after.find { it.kind != led.kind } ?: return
        val stayed = before.any {
            it.kind == followed.kind && it.inShort() == followed.inShort() && it.seenAt >= followed.seenAt
        }
        if (together != null && !stayed) follow(led, followed, together.find { it.kind == followed.kind })
    }

    /**
     * A server that keeps the text and the recording together may have moved the other place as well: to the exact
     * word, which this phone takes in the place of [mine]. It can't when it doesn't know the word itself.
     */
    private suspend fun follow(led: Place, followed: RemotePlace, mine: Place?) {
        if (mine != null && mine.seenAt > led.seenAt) return
        val new = Place(
            work,
            Place.ThisDevice,
            followed.kind,
            followed.fraction,
            followed.at.orEmpty(),
            followed.page,
            led.chapter,
            seenAt = led.seenAt - Progress.Behind,
            sent = true,
            copy = server.copyOf(followed)
        )
        agreed.note(whatOf(new.kind), new.inShort(), followed.inShort())
        if (new.at.isNotEmpty()) rows.replace(mine, new)
    }

    /**
     * Whether the book is read again after a finish [said] at that time. Our own server says so itself. Many others
     * date a place by when they were told, so this phone's own count by when they were made, and not when the book
     * [isAtItsEnd] here: the day it was finished may be that of its first reading.
     */
    suspend fun goesOnAfter(said: Long, isAtItsEnd: Boolean): Boolean {
        if (server.sync.eachDevice) return false
        val there = ofOthers.filter { it.fraction < 1 }
            .map { it.seenAt - server.ahead() }.filterNot(::isInFuture)
        val here = rows.places(work).takeUnless { isAtItsEnd }.orEmpty()
            .filter { it.device == Place.ThisDevice && it.fraction < 1 && server.has(it.kind) }.map { it.seenAt }
        return (there + here).any { it > said + SoonAfter }
    }

    /** Where the reader goes on in a book that isn't finished any more. Null for its beginning. */
    suspend fun lastBeforeEnd(): Place? = rows.places(work).filter { it.fraction < 1 }.sortedByDescending { it.seenAt }
        .firstNotNullOfOrNull(server::place)?.let(::signed)

    /** What has moved on the server since the last look did so by something this phone has told it. */
    suspend fun movedByMe() {
        if (server.sync.eachDevice) return
        val before = last.map { it.kind to it.inShort() }
        last = server.sync.places(server.key)
        val mine = rows.places(work).filter { it.device == Place.ThisDevice }.associateBy { it.kind }
        last.filter { it.kind to it.inShort() !in before }
            // Nor is a place of this phone from before that to be told any more.
            .forEach { agreed.note(whatOf(it.kind), mine[it.kind]?.inShort().orEmpty(), it.inShort()) }
    }

    private fun whatOf(kind: PlaceKind) = "$work $kind"

    private companion object {
        /** What one server dates so close together is one step of the reader's. In milliseconds. */
        const val AtOnce = 5_000L

        /** Some servers know only the file or the page a place is in, and give its start. */
        const val Coarse = 0.01

        /** Less than this is what two clocks may differ. In milliseconds. */
        const val WrongClock = 5 * 60_000L
    }
}

/** Without the time: a server may write its own. */
private fun Place.inShort() = "$fraction $at"

private fun RemotePlace.inShort() = "$fraction ${at.orEmpty()} ${page ?: ""}"
