package org.bookduet.server

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import java.time.Clock
import kotlinx.coroutines.flow.first
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.bookduet.sources.ByName
import org.bookduet.sources.Finish
import org.bookduet.sources.Login
import org.bookduet.sources.RemotePlace
import org.bookduet.sources.Sources
import org.bookduet.sources.Sync
import org.bookduet.sources.Web
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.bookduet.store.Work

/** The places our own server keeps: one for each device, whichever source the book is from. */
@ContributesBinding(AppScope::class)
@Inject
class HttpPlaces(private val sources: Sources, private val http: OkHttpClient, private val clock: Clock) : ByName {

    override suspend fun find(work: Work): ByName.Found? {
        val (id, source) = sources.connected.first()
            .firstNotNullOfOrNull { one -> sources.source(one.id)?.takeIf { it is HasAdvice }?.let { one.id to it } }
            ?: return null
        val (base, headers) = (source as HasAdvice).advice()
        val sync = HttpPlacesSync(Web(http, base, Both(headers, source.login)), work.bookName(), clock)
        return ByName.Found(id, "${work.title}, ${work.author}", sync)
    }

    /** What our half of the server wants to see, and what the source signs with anyway. */
    private class Both(private val headers: Headers, private val login: Login?) : Login {
        override fun sign(request: Request): Request =
            request.newBuilder().apply { headers.forEach { (name, value) -> header(name, value) } }.build()
                .let { login?.sign(it) ?: it }

        override fun renew(refused: Response) = login?.renew(refused) ?: false
    }
}

/** Of one [book]. */
private class HttpPlacesSync(private val web: Web, private val book: BookName, private val clock: Clock) : Sync {
    override val eachDevice = true

    override suspend fun places(key: String): List<RemotePlace> = ask().places.mapNotNull {
        // Another kind comes from a newer app.
        val kind = Kinds.entries.find { (_, name) -> name == it.kind }?.key ?: return@mapNotNull null
        RemotePlace(it.device, it.name, kind, it.fraction, it.at, it.page, it.seenAt, it.chapter)
    }

    override suspend fun send(key: String, place: Place) = send(key, listOf(place))

    override suspend fun send(key: String, places: List<Place>) {
        val _ = ask(
            places = places.map {
                DevicePlace(
                    it.device,
                    it.deviceName.orEmpty(),
                    Kinds.getValue(it.kind),
                    it.fraction,
                    it.at.ifEmpty { null },
                    it.page,
                    it.chapter,
                    it.seenAt
                )
            }
        )
    }

    override suspend fun finished(key: String): Finish? = ask().finished?.run { Finish(at, saidAt) }

    override suspend fun send(key: String, finish: Finish, place: Place?) {
        val _ = ask(finished = Finished(finish.at, finish.saidAt))
    }

    private suspend fun ask(places: List<DevicePlace> = emptyList(), finished: Finished? = null): DevicePlaces =
        web.post("places", PlacesAsked(book, clock.millis(), places, finished))

    private companion object {
        val Kinds = mapOf(PlaceKind.Text to "text", PlaceKind.Audio to "audio")
    }
}
