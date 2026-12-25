package org.bookduet.source.bookorbit

import org.bookduet.sources.Facts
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

/**
 * The server keeps one place in the text and one in the recording, highlights, notes, bookmarks and reading time.
 * A mark in a text has a number of the server's own, so one that was made here is known again by its place.
 */
@Suppress("TooManyFunctions") // Each of what is kept is asked for and sent, in the text and in the recording.
class BookorbitSync internal constructor(private val web: Web) : Sync {
    override val time = true

    /** So it is for a text whose words the server has found in the recording. */
    override suspend fun together(key: String): Boolean =
        orNull { web.get<InStep>("books/$key/read-aloud-sync") }?.state == "enabled"

    override suspend fun places(key: String): List<RemotePlace> {
        val read = web.get<Progress>("reading-progress", "bookId" to key).items.mapNotNull {
            val seen = Facts.millis(it.text.updatedAt) ?: return@mapNotNull null
            RemotePlace(Device, null, PlaceKind.Text, it.percentage / Whole, it.text.cfi, it.text.page, seen)
        }
        return listOfNotNull(read.maxByOrNull { it.seenAt }, listened(key))
    }

    private suspend fun listened(key: String): RemotePlace? {
        val state = orNull { web.get<Playback?>("audiobooks/$key/playback-state") } ?: return null
        val at = web.get<Manifest>("audiobooks/$key/manifest").startOf(state.assetId) + state.positionMs
        val seen = Facts.millis(state.capturedAt) ?: 0
        return RemotePlace(Device, null, PlaceKind.Audio, state.percentage / Whole, "$at", null, seen)
    }

    override suspend fun send(key: String, place: Place) {
        if (place.kind == PlaceKind.Audio) return sendListened(key, place)
        val file = detail(key).text(place.at) ?: return
        val text = Progress.Text(place.at.takeIf(::isCfi), place.page)
        val write = NewProgress.Write(file.id, place.fraction * Whole, Facts.time(place.seenAt), text)
        web.send("PUT", "reading-progress", NewProgress(listOf(write)))
    }

    private suspend fun sendListened(key: String, place: Place) {
        val at = place.at.toLongOrNull() ?: return
        val manifest = web.get<Manifest>("audiobooks/$key/manifest")
        val asset = manifest.assets.lastOrNull { manifest.startOf(it.assetId) <= at } ?: return
        val now = web.get<Playback?>("audiobooks/$key/playback-state")
        val new = NewPlayback(
            asset.assetId,
            (at - manifest.startOf(asset.assetId)).coerceAtMost(asset.durationMs ?: at),
            Facts.time(place.seenAt),
            "$key ${place.at} ${place.seenAt}".asUuid(),
            now?.revision ?: 0,
            manifest.revision
        )
        web.send("PUT", "audiobooks/$key/playback-state", new)
    }

    override suspend fun finished(key: String): Finish? {
        val status = detail(key).readStatus?.takeIf { it.status == Read } ?: return null
        val said = Facts.millis(status.updatedAt) ?: 0
        // At noon it is the same day for almost everybody.
        val at = Facts.millis(status.finishedAt)?.let { minOf(it + HalfDay, said) }
        return Finish(at ?: said, said)
    }

    override suspend fun send(key: String, finish: Finish, place: Place?) = web.send(
        "PATCH",
        "books/$key/status",
        NewStatus(
            if (finish.at ==
                null
            ) Reading else Read,
            finish.at?.let(Facts::time)
        )
    )

    override suspend fun marks(key: String): List<RemoteMark> {
        val highlights = web.get<List<Highlight>>("books/$key/annotations").mapNotNull { it.asMark() }
        val bookmarks = web.get<List<Bookmark>>("books/$key/bookmarks").mapNotNull { it.asMark() }
        val inAudio = orNull { web.get<List<AudioBookmark>>("audiobooks/$key/bookmarks") }.orEmpty()
        return highlights + bookmarks + inAudio.map { it.asMark() }
    }

    override suspend fun send(key: String, mark: Mark) = when {
        mark.inAudio -> sendInAudio(key, mark)
        mark.kind == MarkKind.Bookmark -> sendBookmark(key, mark)
        else -> sendHighlight(key, mark)
    }

    private suspend fun sendHighlight(key: String, mark: Mark) {
        val path = "books/$key/annotations"
        val known = web.get<List<Highlight>>(path).find { it.asMark()?.mark?.isSameAs(mark) == true }
        val page = mark.pageFrom0?.let(Highlight::Page)
        when {
            mark.deleted -> known?.let { delete("$path/${it.id}") }
            known != null ->
                web.send("PATCH", "$path/${known.id}", ChangedHighlight(Colours[mark.colour], mark.note.orEmpty()))
            // On a page without letters the server has only notes, and in a text it wants the words.
            if (page != null) mark.note.isNullOrBlank() else mark.text.isNullOrEmpty() -> Unit
            else -> {
                val file = page?.let { detail(key).text(mark.at)?.id }
                val colour = Colours[mark.colour]
                val cfi = mark.at.takeIf(::isCfi)
                web.send(
                    "POST",
                    path,
                    NewHighlight(cfi, page, file, mark.text.orEmpty(), colour, mark.note, mark.chapter)
                )
            }
        }
    }

    private suspend fun sendBookmark(key: String, mark: Mark) {
        val path = "books/$key/bookmarks"
        val known = web.get<List<Bookmark>>(path).find { it.asMark()?.mark?.isSameAs(mark) == true }
        when {
            mark.deleted -> known?.let { delete("$path/${it.id}") }
            known == null -> {
                val page = mark.pageFrom0
                val file = page?.let { detail(key).text(mark.at)?.id }
                web.send("POST", path, NewBookmark(mark.at.takeIf(::isCfi), page, file, mark.title()))
            }
        }
    }

    /** These have an id of the app's own making. */
    private suspend fun sendInAudio(key: String, mark: Mark) {
        val path = "audiobooks/$key/bookmarks"
        val id = mark.id.asUuid()
        if (mark.deleted) return delete("$path/$id")
        if (web.get<List<AudioBookmark>>(path).any { it.id == id }) return
        web.send("POST", path, NewAudioBookmark(id, mark.at.toLongOrNull() ?: return, mark.title(), mark.note))
    }

    override suspend fun send(key: String, sitting: Sitting) {
        val inAudio = sitting.kind == PlaceKind.Audio
        val file = detail(key).files.find { it.isAudio == inAudio } ?: return
        web.send(
            "POST",
            "books/files/${file.id}/sessions",
            Session(
                sitting.id.asUuid(),
                Facts.time(sitting.startedAt),
                Facts.time(sitting.endedAt),
                sitting.millis / Second,
                if (inAudio) "listen" else "read"
            )
        )
    }

    private suspend fun detail(key: String): Detail = web.get("books/$key")

    private suspend fun delete(path: String) {
        orNull { web.good(web.ask("DELETE", path)) }
    }

    /** Null for what the server doesn't have: a book without a recording has no place in one. */
    private suspend fun <T> orNull(ask: suspend () -> T): T? = try {
        ask()
    } catch (_: SourceProblem.NotFound) {
        null
    }

    private companion object {
        const val Whole = 100
        const val Second = 1000
        const val HalfDay = 12 * 60 * 60 * 1000L
        const val Read = "read"
        const val Reading = "reading"
    }
}
