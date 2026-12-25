package org.bookduet.player

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.bookduet.sources.Narration
import org.bookduet.sources.Opened
import org.bookduet.sources.SourceProblem

/** A book a server's voice reads, chapter by chapter. */
internal class FromServer(
    private val reading: Narrating,
    private val chapters: List<Narration.Chapter>,
    private val files: NarrationFiles,
    private val scope: CoroutineScope
) : Reel {
    override val line = lineOf(chapters)
    override val ahead = 1
    override val guessed = true
    override val made = MutableStateFlow<Double?>(null)
    private var next: Job? = null

    override suspend fun open(piece: Int): Opened {
        try {
            return files.open(reading, chapters[piece].number) { made.value = it }.also { makeNext(piece + 1) }
        } finally {
            made.value = null
        }
    }

    /** Asked for while the one before it is heard: made only at its end, it would be waited for in silence. */
    private fun makeNext(piece: Int) {
        val chapter = chapters.getOrNull(piece)?.takeIf { it.made < 1 && !files.isSaved(reading, it.number) } ?: return
        next?.cancel()
        next = scope.launch {
            try {
                files.narration(reading.source).make(reading.key, reading.voice, chapter.number).collect {}
            } catch (_: SourceProblem) {
                // It is asked for again when its turn comes, and only then has the reader to know.
            }
        }
    }

    override fun close() {
        next?.cancel()
    }
}

internal fun lineOf(chapters: List<Narration.Chapter>): Line {
    val known = chapters.mapNotNull { it.minutes }
    val usual = if (known.isEmpty()) UsualMinutes else known.average().toInt().coerceAtLeast(1)
    val lengths = chapters.map { (it.minutes ?: usual).coerceAtLeast(1) * MillisPerMinute }
    val starts = lengths.runningFold(0L, Long::plus)
    return Line(lengths, chapters.zip(starts) { chapter, at -> Line.Chapter(chapter.title, at) })
}

private const val UsualMinutes = 20
private const val MillisPerMinute = 60_000L
