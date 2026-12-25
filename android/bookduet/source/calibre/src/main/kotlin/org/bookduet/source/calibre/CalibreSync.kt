package org.bookduet.source.calibre

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.bookduet.sources.Facts
import org.bookduet.sources.RemoteMark
import org.bookduet.sources.RemotePlace
import org.bookduet.sources.Sync
import org.bookduet.sources.Web
import org.bookduet.store.Mark
import org.bookduet.store.MarkKind
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind

/** Calibre keeps places and marks for each format of a book. It has no reading time and plays no audiobooks. */
@Suppress("TooManyFunctions") // Marks are looked for in each format.
internal class CalibreSync(private val web: Web) : Sync {
    override val eachDevice = true

    override suspend fun places(key: String): List<RemotePlace> {
        val (library, id) = keyOf(key)
        val formats = formats(key).ifEmpty { return emptyList() }
        return web.get<Map<String, List<LastRead>>>(
            "book-get-last-read-position/$library/${formats.joinToString("_") { "$id-$it" }}"
        ).values.flatten().map {
            val at = it.cfi?.let(Cfi::fromCalibre)
            RemotePlace(it.device, null, PlaceKind.Text, it.fraction, at, null, (it.epoch * Second).toLong())
        }
    }

    override suspend fun send(key: String, place: Place) {
        val at = Cfi.toCalibre(place.at) ?: return
        val (library, id) = keyOf(key)
        val format = formats(key).firstOrNull() ?: return
        val body = SentPlace(place.device, at, place.fraction)
        web.send("POST", "book-set-last-read-position/$library/$id/$format", body)
    }

    /** The server doesn't show the marks of a format that the book hasn't any more. */
    override val namesGone = true

    override suspend fun marks(key: String): List<RemoteMark> = marksByFormat(key).values.flatten()
        // Two formats may each have a "Bookmark 1".
        .sortedBy { it.mark.deleted }.distinctBy { it.id }

    /** The marks made in each of the [formats]. The book may have got another since they were made. */
    private suspend fun marksByFormat(key: String): Map<String, List<RemoteMark>> {
        val (library, id) = keyOf(key)
        val formats = formats(key).ifEmpty { return emptyMap() }
        val all = web.get<Map<String, Annotations>>(
            "book-get-annotations/$library/${formats.joinToString("_") { "$id-$it" }}"
        )
        return formats.associateWith { format ->
            all["$id:$format"]?.all?.values?.flatten().orEmpty().mapNotNull(::markOf)
        }
    }

    override suspend fun send(key: String, mark: Mark) {
        val annotation = annotationOf(mark) ?: return
        val (library, id) = keyOf(key)
        val there = marksByFormat(key)
        val known = there.keys.find { format -> there.getValue(format).any { it.isSameAs(annotation) } }
        val format = known ?: there.keys.firstOrNull() ?: return
        web.send(
            "POST",
            "book-update-annotations/$library/$id/$format",
            mapOf(annotation.type to listOf(annotation))
        )
    }

    /** The formats a place can be in, the one that is read first of all in front. */
    private suspend fun formats(key: String): List<String> {
        val (library, id) = keyOf(key)
        val has = web.get<Metadata>("ajax/book/$id/$library").formats.map { it.uppercase() }
        return Read.filter { it in has }
    }

    private fun RemoteMark.isSameAs(annotation: Annotation) = !mark.deleted && id == annotation.id()

    /** Calibre knows a bookmark by its name alone, and says of one that is gone nothing but that. */
    private fun Annotation.id(): String? = uuid ?: title?.let { "$Bookmark$it" }

    private fun markOf(annotation: Annotation): RemoteMark? = with(annotation) {
        val changed = Facts.millis(timestamp) ?: return null
        val at = if (type == "bookmark") pos?.let(Cfi::fromCalibre)
        else if (start != null && end != null && chapter != null) Cfi.passage(chapter, start, end)
        else null
        val id = id() ?: return null
        val mark = Mark(
            id,
            work = 0,
            kind = if (type == "bookmark") MarkKind.Bookmark else MarkKind.Highlight,
            at = at ?: if (removed == true) "" else return null,
            fraction = 0.0,
            text = text ?: title,
            note = notes,
            colour = Colours.indexOf(style?.get("which")?.jsonPrimitive?.content).coerceAtLeast(0),
            madeAt = changed,
            deleted = removed == true
        )
        RemoteMark(id, mark, changed)
    }

    private fun annotationOf(mark: Mark): Annotation? = when {
        mark.kind == MarkKind.Bookmark -> bookmarkOf(mark)
        mark.deleted -> Annotation("highlight", Facts.time(mark.changedAt), true, mark.id)
        else -> highlightOf(mark)
    }

    private fun bookmarkOf(mark: Mark): Annotation? = Annotation(
        "bookmark",
        Facts.time(mark.changedAt),
        true.takeIf { mark.deleted },
        title = if (mark.id.startsWith(Bookmark)) mark.id.removePrefix(Bookmark) else mark.text ?: mark.id,
        posType = "epubcfi",
        pos = Cfi.toCalibre(mark.at) ?: if (mark.deleted) "" else return null
    )

    private fun highlightOf(mark: Mark): Annotation? {
        val (chapter, start, end) = Cfi.parts(mark.at) ?: return null
        return Annotation(
            "highlight",
            Facts.time(mark.changedAt),
            uuid = mark.id,
            text = mark.text.orEmpty(),
            notes = mark.note,
            start = start,
            end = end,
            chapter = chapter,
            style = buildJsonObject {
                put("type", JsonPrimitive("builtin"))
                put("kind", JsonPrimitive("color"))
                put("which", JsonPrimitive(Colours[mark.colour.coerceIn(Colours.indices)]))
            }
        )
    }

    private companion object {
        const val Second = 1000

        /** What our id of one of Calibre's bookmarks starts with. */
        const val Bookmark = "calibre:"
        val Read = listOf("EPUB", "KEPUB", "FB2", "AZW3", "MOBI", "PDF", "TXT")
        val Colours = listOf("yellow", "green", "blue", "red")
    }
}
