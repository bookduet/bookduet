package org.bookduet.source.komga

import kotlin.math.abs
import org.bookduet.sources.Facts
import org.bookduet.sources.RemotePlace
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.Sync
import org.bookduet.sources.Web
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind

/** The server keeps one place in each book: in an EPUB how far it is, in everything else the page. */
class KomgaSync internal constructor(private val web: Web) : Sync {

    override suspend fun places(key: String): List<RemotePlace> {
        val answer = web.ask("GET", "api/v1/books/$key/progression")
        if (answer.code == NotOpened) return emptyList()
        val told = web.read<Progression>(answer)
        val fraction = told.locator.locations?.totalProgression
        if (fraction != null) {
            val seen = Facts.millis(told.modified) ?: 0
            return listOf(RemotePlace(told.device.id, told.device.name, PlaceKind.Text, fraction, null, null, seen))
        }
        val book = web.get<Book>("api/v1/books/$key")
        val read = book.readProgress ?: return emptyList()
        val pages = book.media.pagesCount.coerceAtLeast(1)
        val device = read.deviceName.orEmpty().ifEmpty { Unknown }
        val at = if (read.completed) 1.0 else read.page.toDouble() / pages
        return listOf(
            RemotePlace(device, device, PlaceKind.Text, at, null, read.page, Facts.millis(read.readDate) ?: 0)
        )
    }

    override suspend fun send(key: String, place: Place) {
        val positions = try {
            web.get<Positions>("api/v1/books/$key/positions").positions
        } catch (_: SourceProblem.NotFound) {
            // Only an EPUB has them.
            return sendPage(key, place)
        }
        val there = positions.minByOrNull { abs((it.locations?.totalProgression ?: 0.0) - place.fraction) } ?: return
        val exact = there.copy(locations = there.locations?.copy(totalProgression = place.fraction))
        val device = Device(place.device, place.deviceName ?: AppName)
        val body = Progression(Facts.time(place.seenAt), device, exact)
        val answer = web.ask("PUT", "api/v1/books/$key/progression", Web.Json.encodeToString(body))
        // Another device was here later.
        if (answer.code != Older) web.good(answer)
    }

    private suspend fun sendPage(key: String, place: Place) {
        val pages = web.get<Book>("api/v1/books/$key").media.pagesCount
        val page = (place.page ?: (place.fraction * pages).toInt()).coerceIn(1, pages.coerceAtLeast(1))
        web.send("PATCH", "api/v1/books/$key/read-progress", PageRead(page, page == pages))
    }

    private companion object {
        const val Unknown = "komga"
        const val AppName = "BookDuet"
        const val NotOpened = 204
        const val Older = 409
    }
}
