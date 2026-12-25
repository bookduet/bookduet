package org.bookduet.player

import android.content.Context
import android.speech.tts.TextToSpeech
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowTextToSpeech

@RunWith(RobolectricTestRunner::class)
class EngineSpeechTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun `no other voice reads in place of one that is gone, as it might be an online one`() {
        val gone = PhoneVoice("gone", Locale.UK, offline = true, quality = 300)
        ShadowTextToSpeech.addLanguageAvailability(Locale.UK)
        val speech = EngineSpeech(context)
        val said = CoroutineScope(Dispatchers.IO).async {
            runCatching { speech.say("Words", gone, File(context.cacheDir, "words.wav")) }
        }
        soon("the engine") { ShadowTextToSpeech.getLastTextToSpeechInstance() != null }
        val engine = shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance())
        engine.onInitListener.onInit(TextToSpeech.SUCCESS)
        soon("an answer") { said.isCompleted }
        assertThat(waitFor { said.await() }.exceptionOrNull()).isInstanceOf(CantSay::class.java)
        assertThat(engine.lastSynthesizeToFileText).isNull()
    }
}
