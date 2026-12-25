@file:Suppress("MagicNumber") // The numbers of the drawings.

package org.bookduet.app.world

import kotlinx.serialization.json.Json
import org.bookduet.app.World
import org.bookduet.server.DevicePlace
import org.bookduet.server.DevicePlaces

private const val Ours = "/api/v1/bookduet"

/** The recording of «Белая гвардия» is on the phone, too. */
val GuardAloud = World.Part {
    val recording = database.books().copies(work("Белая гвардия")).first { it.format == "m4b" }
    database.books().setSaved(recording.id, audioFile("book.m4b").path)
}

/** In the middle of [page], as [Guard] has them: no two screens start a page at the same word. */
private fun onPage(page: Int) = (page - 0.5) / 312

/** The home server knows of a tablet and of a browser in «Белая гвардия». */
val OnOtherDevices = World.Part {
    clockOf24Hours()
    val tablet = DevicePlace("tablet-1", "Tablet", "text", onPage(41), page = 41, seenAt = day(23, 22, 10))
    val all = DevicePlaces(
        listOf(
            tablet,
            tablet.copy(kind = "audio", fraction = 0.155, at = "7080000", page = 44, seenAt = day(23, 21)),
            DevicePlace("web", "Web reader", "text", onPage(12), page = 12, seenAt = day(21, 9))
        )
    )
    answer("POST $Ours/places", Json.encodeToString(all))
}
