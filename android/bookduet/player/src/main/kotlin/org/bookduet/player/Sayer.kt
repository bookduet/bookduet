package org.bookduet.player

import java.io.File
import kotlinx.coroutines.flow.Flow
import org.bookduet.sources.Narration.Placed

/** A machine's voice, of the phone or of a server. */
internal fun interface Sayer {
    /** The sound of [sentence], in [to] unless it is kept elsewhere. Throws what [troubleOf] knows. */
    suspend fun say(sentence: Placed, to: File): File
}

/** Who reads a book, and those the reader chooses while it is heard. */
internal typealias Sayers = Pair<Sayer, Flow<Sayer>>

internal data class PhoneSays(private val speech: AllowedSpeech, private val voice: PhoneVoice) : Sayer {
    override suspend fun say(sentence: Placed, to: File): File = to.also { speech.say(sentence.text, voice, it) }
}
