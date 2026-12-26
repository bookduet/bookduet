package org.bookduet.library

import kotlinx.coroutines.flow.StateFlow

/** What is being listened to, whether a narrator or a voice made by a machine reads it. */
data class Playing(
    val work: Long,
    val title: String,
    val author: String,
    val cover: String?,
    val paused: Boolean,
    val chapter: String?,
    val chapterIndex: Int,
    val chapters: List<Chapter>,
    /** Since the start of the book. */
    val atMillis: Long,
    /** A guess when a voice made by a machine reads. */
    val ofMillis: Long?,
    val speed: Float,
    val sleep: Sleep?,
    /** The sentence being read, as a place in the text, when the voice and the text are known to match. */
    val sentence: String? = null,
    /** Why nothing is heard, in words for the reader. The place is kept. */
    val problem: String? = null,
    val voice: Voice? = null,
    /** The last word was said. */
    val finished: Boolean = false,
    /** The copy whose text [sentence] is a place in. In another one it means nothing. Null when nobody knows. */
    val textOf: Long? = null
) {
    /** Where the chapter that is heard starts and ends, in milliseconds since the start of the book. */
    val chapterStart: Long get() = chapters.getOrNull(chapterIndex)?.atMillis ?: 0

    val chapterEnd: Long get() = chapters.getOrNull(chapterIndex + 1)?.atMillis ?: ofMillis ?: atMillis

    /** How many minutes one still listens to the chapter, at the speed it is read. */
    val minutesLeft: Int get() = ((chapterEnd - atMillis) / speed / MillisPerMinute).toInt()

    data class Chapter(val title: String, val atMillis: Long)

    private companion object {
        const val MillisPerMinute = 60_000L
    }
}

/** When playing stops by itself. */
sealed interface Sleep {
    data object EndOfChapter : Sleep

    /** [until] on the phone's clock, in milliseconds since 1970. */
    data class At(val until: Long) : Sleep
}

/** Who reads aloud. */
sealed interface Voice {
    /** An audiobook: one of the copies. */
    data class Narrator(val copy: Long) : Voice

    /** Made on the reader's own server. */
    data class Server(val source: String, val voice: String) : Voice

    data object Phone : Voice
}

/** The player, wherever it runs. */
interface Listening {
    val now: StateFlow<Playing?>

    /** Plays [work] from [atMillis], or from the reader's place, with [voice], or the one used last. */
    fun play(work: Long, voice: Voice? = null, atMillis: Long? = null)

    /**
     * Plays [work] from [place], as the reader's page writes places. [fraction] is where that is in the whole text, for
     * a voice that doesn't know the text. [copy] is the one with that place, when it is known.
     */
    fun playFrom(work: Long, place: String, fraction: Double, copy: Long? = null)

    fun pause()

    fun resume()

    fun skip(seconds: Int)

    fun seek(atMillis: Long)

    fun speed(speed: Float)

    fun sleep(sleep: Sleep?)

    fun stop()
}
