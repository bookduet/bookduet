package org.bookduet.player

import java.io.File
import org.bookduet.player.text.BookText
import org.bookduet.player.text.Cfi
import org.bookduet.player.text.Sentence
import org.bookduet.sources.Opened

/**
 * A book the phone says, sentence by sentence. Each is said a little before it is heard and forgotten soon after, in
 * [folder], which is this book's alone.
 */
internal class Spoken(
    book: BookText,
    override val textOf: Long,
    private val speech: AllowedSpeech,
    private val voice: PhoneVoice,
    private val folder: File
) : Reel {
    private val sentences = book.chapters.flatMap { it.sentences }
    override val line = lineOf(book)
    override val ahead = 6
    override val guessed = true

    init {
        folder.deleteRecursively()
        folder.mkdirs()
    }

    override suspend fun open(piece: Int): Opened {
        folder.listFiles().orEmpty().filter { it.piece() < piece - Behind || it.piece() > piece + 2 * ahead }
            .forEach { it.delete() }
        val file = folder.resolve("$piece.wav")
        if (!file.exists()) {
            val half = folder.resolve("$piece.half")
            speech.say(sentences[piece].text, voice, half)
            half.renameTo(file)
        }
        return Opened.Here(file.path)
    }

    private fun File.piece() = nameWithoutExtension.toInt()

    override fun sentence(piece: Int): Sentence = sentences[piece]

    private val places by lazy { sentences.map { sentence -> sentence.at?.let(Cfi::of) } }

    override fun pieceAt(place: String): Int? {
        val wanted = Cfi.of(place) ?: return null
        return places.indexOfLast { it != null && it <= wanted }.takeIf { it >= 0 }
    }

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
