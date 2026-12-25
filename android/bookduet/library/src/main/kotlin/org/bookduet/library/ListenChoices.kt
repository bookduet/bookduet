package org.bookduet.library

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first

/** How the reader likes to listen. */
object ListenChoices {
    val Speed = choice("listen.speed", 1.0)

    /** Whether every book has [Speed], or each may have its own. */
    val OneSpeed = choice("listen.speed.one", false)
    val SkipBack = choice("listen.back", 15)
    val SkipForward = choice("listen.forward", 15)

    /** Says again what was heard just before a pause. */
    val StepBack = choice("listen.stepBack", true)

    /** The sleep timer gets quieter first, and goes back to where it began to. */
    val FadeOut = choice("listen.sleep.fade", true)

    /** What the timer beside the play button of the notification does, in minutes, or [EndOfChapter]. */
    val Sleep = choice("listen.sleep", EndOfChapter)

    /** Who reads a book that has no narrator. */
    val Aloud = choice("listen.aloud", Reader.Server)

    const val EndOfChapter = 0

    val Skips = listOf(5, 10, 15, 30)

    enum class Reader { Server, Phone }

    /** The speed of one book, until it is changed that of all. */
    fun speedOf(work: Long) = Choice<Double?>("listen.speed.$work", null, { it.toString() }, String::toDoubleOrNull)

    /** The [ReadingVoice.id] for books in [language]. Null follows [Aloud]. */
    fun voiceFor(language: String) = text("listen.voice.$language")

    /** The voice a book was last listened to with. */
    fun voiceOf(work: Long) =
        Choice<Voice?>("listen.reader.$work", null, { it?.let(::writtenOf).orEmpty() }, ::voiceOf)

    private fun text(name: String) = Choice<String?>(name, null, { it.orEmpty() }, { it.ifEmpty { null } })

    private fun writtenOf(voice: Voice) = when (voice) {
        is Voice.Narrator -> "narrator ${voice.copy}"
        is Voice.Server -> "server ${voice.source} ${voice.voice}"
        Voice.Phone -> "phone"
    }

    private fun voiceOf(written: String): Voice? {
        val parts = written.split(' ', limit = 3)
        return when (parts[0]) {
            "narrator" -> parts.getOrNull(1)?.toLongOrNull()?.let(Voice::Narrator)
            "server" -> if (parts.size == 3) Voice.Server(parts[1], parts[2]) else null
            "phone" -> Voice.Phone
            else -> null
        }
    }
}

/** How fast [work] is read aloud, or any book when it is null. */
fun Settings.speedOf(work: Long?): Flow<Double> = combine(
    of(ListenChoices.OneSpeed),
    of(ListenChoices.Speed),
    of(ListenChoices.speedOf(work ?: 0))
) { one, all, own -> if (one || work == null) all else own ?: all }

/** Changes the speed of [work], or of every book when they all have one or [work] is null. */
suspend fun Settings.setSpeed(work: Long?, speed: Double) {
    if (work == null || of(ListenChoices.OneSpeed).first()) {
        set(ListenChoices.Speed, speed)
    } else {
        set(ListenChoices.speedOf(work), speed)
    }
}
