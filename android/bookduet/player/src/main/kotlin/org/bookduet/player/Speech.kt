package org.bookduet.player

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice as EngineVoice
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.io.File
import java.io.IOException
import java.util.Locale
import kotlin.coroutines.resume
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.bookduet.library.Choices
import org.bookduet.library.Settings

/** A voice of the phone. [name] is the engine's own, for a machine. */
data class PhoneVoice(val name: String, val language: Locale, val offline: Boolean, val quality: Int)

/** What the phone can say by itself. Tests give their own: only a real phone has an engine. */
interface Speech {
    /** Empty when the phone has no engine. */
    suspend fun voices(): List<PhoneVoice>

    /** Writes [text], said by [voice], to a sound file. Throws [CantSay]. */
    suspend fun say(text: String, voice: PhoneVoice, to: File)
}

/** The engine is missing, or doesn't manage. */
class CantSay : IOException("can't say it")

/** Says only what the reader lets a voice have: one that needs a connection sends the text to its maker. */
@Inject
internal class AllowedSpeech(private val speech: Speech, private val settings: Settings) {
    /** Also those that may not say anything, so that the reader can be told why. */
    suspend fun voices(): List<PhoneVoice> = speech.voices()

    suspend fun allows(voice: PhoneVoice): Boolean = voice.offline || settings.of(Choices.AiOutside).first()

    /** Asks anew each time: the reader may think better of it in the middle of a book. */
    suspend fun say(text: String, voice: PhoneVoice, to: File) {
        if (!allows(voice)) throw CantSay()
        speech.say(text, voice, to)
    }
}

@ContributesBinding(AppScope::class)
@SingleIn(AppScope::class)
@Inject
class EngineSpeech(private val context: Context) : Speech {
    private val one = Mutex()
    private var started: TextToSpeech? = null

    override suspend fun voices(): List<PhoneVoice> = one.withLock {
        // An engine that is being updated has no list at all.
        engine()?.voices.orEmpty().filterNot { TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED in it.features.orEmpty() }
            .map { PhoneVoice(it.name, it.locale, !it.isNetworkConnectionRequired, it.quality) }
            .sortedWith(
                compareByDescending<PhoneVoice> { it.offline }.thenByDescending { it.quality }.thenBy { it.name }
            )
    }

    override suspend fun say(text: String, voice: PhoneVoice, to: File) = one.withLock {
        val engine = engine() ?: throw CantSay()
        // The engine's own choice in its place might be an online one.
        val known: EngineVoice? = engine.voices?.find { it.name == voice.name }
        if (known == null || engine.setVoice(known) < TextToSpeech.SUCCESS || !engine.write(text, to)) {
            to.delete()
            throw CantSay()
        }
    }

    /** Whether it did. */
    private suspend fun TextToSpeech.write(text: String, to: File): Boolean = suspendCancellableCoroutine { answer ->
        setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String) = Unit

            override fun onDone(id: String) = say(id, true)

            @Deprecated("Android asks for it")
            override fun onError(id: String) = say(id, false)

            override fun onError(id: String, code: Int) = say(id, false)

            override fun onStop(id: String, interrupted: Boolean) = say(id, false)

            // What was asked before and given up may still end.
            private fun say(id: String, done: Boolean) {
                if (id == to.path && answer.isActive) answer.resume(done)
            }
        })
        val asked = synthesizeToFile(text, Bundle.EMPTY, to, to.path)
        if (asked != TextToSpeech.SUCCESS) answer.resume(false)
        answer.invokeOnCancellation { stop() }
    }

    /** Started when it is first needed: it is another app, and takes a while. */
    private suspend fun engine(): TextToSpeech? = started ?: withContext(Dispatchers.Main) {
        val status = CompletableDeferred<Int>()
        val engine = TextToSpeech(context) { status.complete(it) }
        engine.takeIf { status.await() == TextToSpeech.SUCCESS }.also { started = it }
            ?: null.also { engine.shutdown() }
    }
}
