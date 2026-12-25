package org.bookduet.source.audiobookshelf

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID
import kotlinx.serialization.json.JsonPrimitive
import org.bookduet.sources.Finish
import org.bookduet.sources.RemoteMark
import org.bookduet.sources.RemotePlace
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.Sync
import org.bookduet.sources.Web
import org.bookduet.store.Mark
import org.bookduet.store.MarkKind
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.bookduet.store.Sitting

/** The server keeps one place in the audiobook and one in the text, bookmarks in the audiobook, and listening time. */
@Suppress("TooManyFunctions") // Each of what is kept is asked for and sent.
class AudiobookshelfSync internal constructor(private val web: Web) : Sync {
    override val time = true

    override suspend fun places(key: String): List<RemotePlace> {
        val progress = progress(key) ?: return emptyList()
        val seen = progress.lastUpdate ?: 0
        val listened = progress.currentTime?.takeIf { it > 0 }?.let {
            RemotePlace(Device, null, PlaceKind.Audio, progress.fraction(it), "${it.inMillis()}", null, seen)
        }
        val read = progress.ebookLocation?.content?.takeIf { it.isNotEmpty() }?.let {
            val page = it.toIntOrNull()
            RemotePlace(
                Device,
                null,
                PlaceKind.Text,
                progress.ebookProgress ?: 0.0,
                it.takeIf { page == null },
                page,
                seen
            )
        }
        return listOfNotNull(listened, read)
    }

    /** A finished audiobook is all heard, for the server, wherever the reader was in it. */
    private fun MediaProgress.fraction(at: Double): Double {
        val whole = duration?.takeIf { isFinished == true && it > 0 } ?: return progress ?: 0.0
        return (at / whole).coerceAtMost(1.0)
    }

    override suspend fun finished(key: String): Finish? {
        val progress = progress(key)?.takeIf { it.isFinished == true } ?: return null
        val at = progress.finishedAt ?: progress.lastUpdate ?: 0
        return Finish(at, at)
    }

    override suspend fun send(key: String, finish: Finish, place: Place?) {
        val path = "api/me/progress/$key"
        if (finish.at != null) {
            return web.send("PATCH", path, MediaProgress(isFinished = true, finishedAt = finish.at))
        }
        val was = progress(key)?.takeIf { it.isFinished == true } ?: return
        web.send("PATCH", path, MediaProgress(isFinished = false))
        // The server has now put the audiobook back to its beginning.
        val (at, whole) = (was.currentTime ?: return) to (was.duration ?: return)
        when {
            whole - at > AtItsEnd -> web.send(
                "PATCH",
                path,
                MediaProgress(whole, at / whole, at, lastUpdate = finish.saidAt)
            )
            place?.kind == PlaceKind.Audio -> send(key, place)
        }
    }

    override suspend fun send(key: String, place: Place) {
        val body = if (place.kind == PlaceKind.Audio) {
            val seconds = (place.at.toLongOrNull() ?: return).inSeconds()
            MediaProgress(
                currentTime = seconds,
                progress = place.fraction,
                duration = place.fraction.takeIf { it > 0 }?.let { seconds / it },
                // Nothing about one that isn't: the server would put it back to its beginning.
                isFinished = true.takeIf { place.fraction >= 1 },
                lastUpdate = place.seenAt
            )
        } else {
            // The server's reader would start anew without one.
            if (place.at.isEmpty()) return
            MediaProgress(
                ebookLocation = JsonPrimitive(place.at),
                ebookProgress = place.fraction,
                lastUpdate = place.seenAt
            )
        }
        web.send("PATCH", "api/me/progress/$key", body)
    }

    override suspend fun marks(key: String): List<RemoteMark> =
        web.get<Me>("api/me").bookmarks.filter { it.libraryItemId == key }.map {
            val made = it.createdAt ?: 0
            val mark = Mark(
                "$Ours$key:${it.time.toLong()}",
                work = 0,
                kind = MarkKind.Bookmark,
                inAudio = true,
                at = "${it.time.inMillis()}",
                fraction = 0.0,
                text = it.title,
                madeAt = made
            )
            RemoteMark(mark.id, mark, made)
        }

    /** The server knows a bookmark by its second, and nothing of highlights. */
    override suspend fun send(key: String, mark: Mark) {
        if (!mark.inAudio || mark.kind != MarkKind.Bookmark) return
        val time = (mark.at.toLongOrNull() ?: return).inSeconds().toLong()
        if (mark.deleted) {
            try {
                web.good(web.ask("DELETE", "api/me/item/$key/bookmark/$time"))
            } catch (_: SourceProblem.NotFound) {
                // Gone already.
            }
            return
        }
        val known = web.get<Me>("api/me").bookmarks.any { it.libraryItemId == key && it.time.toLong() == time }
        val body = Bookmark(time = time.toDouble(), title = mark.note ?: mark.text ?: mark.chapter.orEmpty())
        web.send(if (known) "PATCH" else "POST", "api/me/item/$key/bookmark", body)
    }

    /** Only listening: the server has no time for reading. */
    override suspend fun send(key: String, sitting: Sitting) {
        if (sitting.kind != PlaceKind.Audio) return
        // The server moves the reader's place to where a session ended, so it is told the place it has.
        val progress = progress(key)
        val now = progress?.currentTime ?: 0.0
        val day = Instant.ofEpochMilli(sitting.startedAt).atZone(ZoneOffset.UTC)
        val session = Session(
            id = UUID.nameUUIDFromBytes(sitting.id.toByteArray()).toString(),
            libraryItemId = key,
            duration = progress?.duration ?: 0.0,
            date = "${day.toLocalDate()}",
            dayOfWeek = day.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH),
            startTime = now,
            currentTime = now,
            timeListening = sitting.millis / Second,
            startedAt = sitting.startedAt,
            updatedAt = sitting.endedAt
        )
        web.send("POST", "api/session/local-all", Sessions(listOf(session), Device(DeviceId)))
    }

    private suspend fun progress(key: String): MediaProgress? = try {
        web.get<MediaProgress>("api/me/progress/$key")
    } catch (_: SourceProblem.NotFound) {
        null
    }

    private fun Double.inMillis() = (this * Second).toLong()

    private fun Long.inSeconds() = toDouble() / Second

    private companion object {
        const val Second = 1000

        /** For the server an audiobook with no more than these seconds left is finished. */
        const val AtItsEnd = 10

        /** It doesn't say which device a place is from. */
        const val Device = "audiobookshelf"
        const val DeviceId = "bookduet"

        /** What our id of one of its bookmarks starts with. */
        const val Ours = "audiobookshelf:"
    }
}
