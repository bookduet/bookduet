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
    /** Null while the length isn't known, as with a phone's voice. */
    val ofMillis: Long?,
    val speed: Float,
    val sleep: Sleep?,
    /** The sentence being read, as a place in the text, when the voice and the text are known to match. */
    val sentence: String? = null,
    val problem: String? = null
) {
    data class Chapter(val title: String, val atMillis: Long)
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

    fun pause()

    fun resume()

    fun skip(seconds: Int)

    fun seek(atMillis: Long)

    fun speed(speed: Float)

    fun sleep(sleep: Sleep?)

    fun stop()
}
