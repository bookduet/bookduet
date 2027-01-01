package org.bookduet.player

import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import org.bookduet.player.text.BookText
import org.bookduet.player.text.Sentence
import org.bookduet.player.text.at
import org.bookduet.player.text.places
import org.bookduet.sources.Opened

/**
 * A book that a machine says, sentence by sentence. Each is said a little before it is heard and forgotten soon after,
 * in [folder], which is this book's alone.
 */
internal class Spoken(
    book: BookText,
    override val textOf: Long,
    voice: Sayer,
    /** Those the reader chooses while the book is heard. */
    others: Flow<Sayer>,
    private val folder: File
) : Reel {
    private val sentences = book.chapters.flatMap { it.sentences }
    private val placed = book.chapters.flatMap { it.placed() }
    override val line = lineOf(book)
    override val ahead = 6
    override val guessed = true

    /** Who says the next sentence. What the one before has said beyond that is of no use: [turn] tells them apart. */
    private class Speaker(val voice: Sayer, val turn: Int)

    @Volatile private var speaker = Speaker(voice, 0)

    override val changes: Flow<Unit> = others.filter { it != speaker.voice }
        .map { speaker = Speaker(it, speaker.turn + 1) }

    /** A server's voice has learnt a word. Another voice of the phone goes on with the next sentence. */
    override val changesHeard = voice is SavedReading

    init {
        folder.deleteRecursively()
    }

    override suspend fun open(piece: Int): Opened {
        val now = speaker
        folder.listFiles().orEmpty()
            .filter { it.turn() < now.turn || it.piece() < piece - Behind || it.piece() > piece + 2 * ahead }
            .forEach { it.delete() }
        val file = folder.resolve("$piece-${now.turn}.sound")
        if (file.exists()) return Opened.Here(file.path)
        val half = folder.resolve("$piece-${now.turn}.half")
        // The one that was open before may have taken the folder with it.
        folder.mkdirs()
        val said = now.voice.say(placed[piece], half)
        if (said == half) half.renameTo(file)
        return Opened.Here(if (said == half) file.path else said.path)
    }

    private fun File.piece() = nameWithoutExtension.substringBefore('-').toInt()

    private fun File.turn() = nameWithoutExtension.substringAfter('-').toInt()

    override fun sentence(piece: Int): Sentence = sentences[piece]

    private val places by lazy { sentences.places() }

    override fun pieceAt(place: String): Int? = places.at(place)

    override fun close() {
        folder.deleteRecursively()
    }

    private companion object {
        /** How many heard ones to keep, for a step back. */
        const val Behind = 4
    }
}

/** How long a voice takes for a text, before it has said it: about fifteen letters in a second, and a breath. */
internal fun lineOf(book: BookText): Line {
    val lengths = book.chapters.map { chapter -> chapter.sentences.map { it.text.length * MillisPerLetter + Breath } }
    val starts = lengths.runningFold(0L) { at, chapter -> at + chapter.sum() }
    return Line(lengths.flatten(), book.chapters.zip(starts) { chapter, at -> Line.Chapter(chapter.title, at) })
}

private const val MillisPerLetter = 65L
private const val Breath = 350L
