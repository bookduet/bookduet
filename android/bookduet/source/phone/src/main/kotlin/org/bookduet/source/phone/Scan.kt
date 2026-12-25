package org.bookduet.source.phone

import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.withContext
import org.bookduet.sources.Facts
import org.bookduet.sources.SourceProblem
import org.bookduet.store.AudioFormats
import org.bookduet.store.FolderFile
import org.bookduet.store.FolderFiles
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile

/**
 * One walk through the reader's folders. A file that hasn't changed since the last one isn't opened: what was read in
 * it is in the database, written piece by piece, so that a walk that is broken off goes on where it was.
 */
internal class Scan(
    private val source: String,
    private val documents: Documents,
    private val files: FolderFiles,
    private val reader: Reader,
    private val out: FlowCollector<List<FoundBook>>
) {
    private val seen = HashSet<String>()
    private var missing = false

    /** Throws at the end when a folder or a file couldn't be read, so that nothing there counts as deleted. */
    suspend fun through(trees: List<String>) {
        trees.forEach { tree ->
            val root = withContext(AtOnce) { documents.root(tree) }
            if (root == null) missing = true else walk(root)
        }
        if (missing) throw SourceProblem.NotFound()
        files.keys(source).filterNot(seen::contains).chunked(Many).forEach { files.forget(source, it) }
    }

    /** [parents] are the folders between the picked one and this. */
    private class Place(val folder: Doc, val parents: List<String>?)

    private suspend fun walk(root: Doc) {
        val left = ArrayDeque(listOf(Place(root, null)))
        while (left.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val place = left.removeLast()
            // Picked twice, or inside another one that was.
            if (!seen.add(place.folder.key)) continue
            val here = inside(place.folder)
            val below = place.parents?.plus(place.folder.name).orEmpty()
            val (discs, folders) = here.filter { it.isFolder }.partition { isDisc(it.name) }
            val sound = here.sound().map { it to "" }.toMutableList()
            val books = here.texts().toMutableList()
            discs.filter { seen.add(it.key) }.forEach { disc ->
                val more = inside(disc)
                sound += more.sound().map { it to disc.name }
                books += more.texts()
                left += more.filter { it.isFolder }.map { Place(it, below + disc.name) }
            }
            books.chunked(Piece).forEach { some -> out.emit(read(some).filter { it.refused == null }.map(::textOf)) }
            listen(sound, place)
            left += folders.asReversed().map { Place(it, below) }
        }
    }

    private suspend fun inside(folder: Doc) =
        withContext(AtOnce) { documents.inside(folder) } ?: emptyList<Doc>().also { missing = true }

    private fun List<Doc>.sound() = filter { !it.isFolder && formatOf(it.name) in AudioFormats }

    private fun List<Doc>.texts() =
        filter { !it.isFolder && formatOf(it.name).let { format -> format != null && format !in AudioFormats } }

    /** What is in [docs], from the database where nothing changed. */
    private suspend fun read(docs: List<Doc>): List<FolderFile> {
        val known = files.of(source, docs.map { it.key }).associateBy { it.key }
        val read = coroutineScope {
            docs.map { doc ->
                async(AtOnce) { known[doc.key]?.takeIf { it.isStill(doc) } ?: reader.read(source, doc) }
            }.awaitAll()
        }.mapIndexedNotNull { index, file ->
            if (file == null) missing = true
            // What it was is better than nothing until it can be read.
            file ?: known[docs[index].key]
        }
        seen += read.map { it.key }
        files.put(read.filter { it !== known[it.key] })
        return read
    }

    private suspend fun listen(sound: List<Pair<Doc, String>>, place: Place) {
        val disc = sound.associate { (doc, disc) -> doc.key to disc }
        val tracks = sound.map { it.first }.chunked(Piece).flatMap { read(it) }.filter { it.refused == null }
            .map { Track(it, it.what, disc.getValue(it.key)) }.filterNot { it.info.isFilm && it.format == "mp4" }
        val books = audiobooksIn(tracks, isPicked = place.parents == null)
        val parts = books.flatMap { book ->
            book.tracks.mapIndexed { index, track -> track.file.copy(book = keyOf(book, place), part = index) }
        }
        files.put(parts - tracks.map { it.file }.toSet())
        books.map { audioOf(it, place) }.chunked(Piece).forEach { out.emit(it) }
    }

    /** That of its only file, or of the folder with what tells the book from others there. */
    private fun keyOf(book: Audiobook, place: Place) =
        book.tracks.singleOrNull()?.file?.key ?: "${place.folder.key}#${book.apart}"

    private fun audioOf(book: Audiobook, place: Place): FoundBook {
        val first = book.tracks.first()
        val info = first.info
        val isWhole = book.tracks.size == 1
        val named = if (isWhole) namedBy(first.name, place.parents.orEmpty()) else namedBy(place.folder.name)
        val millis = book.tracks.mapNotNull { it.info.millis }.takeIf { it.isNotEmpty() }?.sum()
        val minutes = millis?.let { (it / MillisInMinute).roundToInt().coerceAtLeast(1) }
        val said = book.album ?: info.title.takeIf { isWhole }
        return info.toBook(
            keyOf(book, place),
            book.tracks.firstNotNullOfOrNull { it.file.cover },
            said ?: named.title,
            info.author ?: named.author ?: place.parents?.lastOrNull(),
            FoundFile(
                first.format,
                book.tracks.sumOf { it.file.bytes },
                info.narrator,
                minutes,
                saved = if (isWhole) first.file.address else place.folder.address
            )
        ).copy(minutes = minutes)
    }

    private fun textOf(file: FolderFile): FoundBook {
        val info = file.what
        val named = namedBy(nameWithoutEnding(file.name))
        return info.toBook(
            file.key,
            file.cover,
            info.title ?: named.title,
            info.author ?: named.author.takeIf { info.title == null },
            FoundFile(formatOf(file.name).orEmpty(), file.bytes, pages = info.pages, saved = file.address)
        )
    }

    private companion object {
        const val Piece = 100
        const val Many = 5_000
        const val MillisInMinute = 60_000.0

        /** A phone's storage gets no faster when more is asked of it. */
        val AtOnce = Dispatchers.IO.limitedParallelism(4)
    }
}

private fun FolderFile.isStill(doc: Doc) =
    changedAt == doc.changedAt && bytes == doc.bytes && name == doc.name && address == doc.address

private fun Info.toBook(key: String, cover: String?, title: String, author: String?, file: FoundFile) = FoundBook(
    key, title, author.orEmpty(), listOf(file), series, seriesNumber, Facts.language(language), about, genres, pages,
    null, year, isbn, cover
)
