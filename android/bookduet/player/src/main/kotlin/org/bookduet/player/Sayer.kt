package org.bookduet.player

import java.io.File
import kotlinx.coroutines.flow.Flow

/** A machine's voice, of the phone or of a server. */
internal fun interface Sayer {
    /** The sound of [text], in [to] unless it is kept elsewhere. Throws what [troubleOf] knows. */
    suspend fun say(text: String, to: File): File
}

/** Who reads a book, and those the reader chooses while it is heard. */
internal typealias Sayers = Pair<Sayer, Flow<Sayer>>

internal data class PhoneSays(private val speech: AllowedSpeech, private val voice: PhoneVoice) : Sayer {
    override suspend fun say(text: String, to: File): File = to.also { speech.say(text, voice, it) }
}
