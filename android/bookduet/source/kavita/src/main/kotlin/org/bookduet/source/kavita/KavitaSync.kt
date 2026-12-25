package org.bookduet.source.kavita

import org.bookduet.sources.Facts
import org.bookduet.sources.Finish
import org.bookduet.sources.RemotePlace
import org.bookduet.sources.Sync
import org.bookduet.sources.Web
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind

/** The server keeps one place in each book: a page, which in an EPUB is one of its files. */
class KavitaSync internal constructor(private val web: Web) : Sync {

    override suspend fun places(key: String): List<RemotePlace> {
        val progress = web.get<Progress>("api/Reader/get-progress", "chapterId" to key)
        // It has an answer for a book that was never opened too, dated in the year 1.
        val seen = Facts.millis(progress.lastModifiedUtc)?.takeIf { it > 0 } ?: return emptyList()
        val info = info(key)
        val fraction = (progress.pageNum.toDouble() / info.pages.coerceAtLeast(1)).coerceIn(0.0, 1.0)
        val page = (progress.pageNum + 1).takeIf { info.seriesFormat != Epub }
        return listOf(RemotePlace(Device, null, PlaceKind.Text, fraction, null, page, seen))
    }

    /** A book is finished at its last page. */
    override suspend fun finished(key: String): Finish? {
        val last = places(key).singleOrNull()?.takeIf { it.fraction >= 1 } ?: return null
        return Finish(last.seenAt, last.seenAt)
    }

    override suspend fun send(key: String, finish: Finish, place: Place?) {
        if (finish.at != null) return send(key, 1.0)
        if (finished(key) != null) send(key, place?.fraction ?: 0.0)
    }

    override suspend fun send(key: String, place: Place) = send(key, place.fraction)

    private suspend fun send(key: String, fraction: Double) {
        val info = info(key)
        val page = (fraction * info.pages).toInt().coerceIn(0, info.pages)
        web.send(
            "POST",
            "api/Reader/progress",
            Progress(info.volumeId, key.toInt(), page, info.seriesId, info.libraryId)
        )
    }

    private suspend fun info(key: String): ChapterInfo = web.get("api/Reader/chapter-info", "chapterId" to key)

    private companion object {
        /** It doesn't say which device a place is from. */
        const val Device = "kavita"
        const val Epub = 3
    }
}
