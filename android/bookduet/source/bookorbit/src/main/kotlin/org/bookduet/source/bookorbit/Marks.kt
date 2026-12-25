package org.bookduet.source.bookorbit

import java.util.UUID
import org.bookduet.sources.Facts
import org.bookduet.sources.RemoteMark
import org.bookduet.store.Mark
import org.bookduet.store.MarkKind

// The server's highlights and bookmarks as ours, and ours as it wants them.

/** It doesn't say which device a place or a mark is from. */
internal const val Device = "bookorbit"

/** Its yellow, green, blue and pink, in the order of ours. */
internal val Colours = listOf("#FACC15", "#4ADE80", "#38BDF8", "#F472B6")

internal fun Highlight.asMark(): RemoteMark? = Mark(
    "$Device:highlight:$id",
    work = 0,
    kind = MarkKind.Highlight,
    at = cfi ?: page?.let { "${it.page + 1}" } ?: return null,
    fraction = 0.0,
    text = text.ifEmpty { null },
    note = note?.ifEmpty { null },
    colour = Colours.indexOf(color.uppercase()).coerceAtLeast(0),
    chapter = chapterTitle,
    page = page?.let { it.page + 1 },
    madeAt = 0
).dated(createdAt, updatedAt ?: createdAt)

internal fun Bookmark.asMark(): RemoteMark? {
    val page = pageIndex?.let { it + 1 }
    return bookmark("$Device:bookmark:$id", cfi ?: page?.toString() ?: return null, title, note)
        .copy(page = page).dated(createdAt, updatedAt)
}

internal fun AudioBookmark.asMark(): RemoteMark =
    bookmark(id, "$positionMs", title, note).copy(inAudio = true).dated(createdAt, updatedAt)

private fun bookmark(id: String, at: String, text: String, note: String?) =
    Mark(id, work = 0, MarkKind.Bookmark, at = at, fraction = 0.0, text = text, note = note, madeAt = 0)

private fun Mark.dated(made: String, changed: String): RemoteMark {
    val dated = copy(madeAt = Facts.millis(made) ?: 0, changedAt = Facts.millis(changed) ?: 0)
    return RemoteMark(id, dated, dated.changedAt)
}

internal fun Mark.isSameAs(other: Mark) = id == other.id || at == other.at

internal val Mark.pageFrom0 get() = if (isCfi(at)) null else (page ?: at.toIntOrNull())?.minus(1)

internal fun Mark.title() = text ?: note ?: chapter ?: page?.toString() ?: "BookDuet"

/** Itself, if it is one already. */
internal fun String.asUuid(): String = try {
    UUID.fromString(this).toString()
} catch (_: IllegalArgumentException) {
    UUID.nameUUIDFromBytes(toByteArray()).toString()
}
