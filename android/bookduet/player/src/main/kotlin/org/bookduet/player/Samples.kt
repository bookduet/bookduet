package org.bookduet.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player as SoundPlayer
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.time.Clock
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.bookduet.sources.Opened

/** Lets one hear a voice, over whatever plays: the book pauses by itself while something else is heard. */
@SingleIn(AppScope::class)
@Inject
internal class Samples(private val context: Context, private val http: OkHttpClient, private val clock: Clock) {
    private var last: ExoPlayer? = null

    /** Today's date: words that are right in every language. */
    suspend fun hear(speech: AllowedSpeech, voice: PhoneVoice) {
        val file = context.cacheDir.resolve("sample.wav")
        val words = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(voice.language)
        speech.say(words.format(LocalDate.now(clock)), voice, file)
        hear(Opened.Here(file.path))
    }

    @OptIn(UnstableApi::class)
    suspend fun hear(sound: Opened) = withContext(Dispatchers.Main) {
        last?.release()
        val player = ExoPlayer.Builder(context).setAudioAttributes(ShortSpeech, true).build()
        last = player
        player.addListener(object : SoundPlayer.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == SoundPlayer.STATE_ENDED) player.release()
            }

            override fun onPlayerError(error: PlaybackException) = player.release()
        })
        player.setMediaSource(soundsOf(context, http) { sound }.createMediaSource(itemOf(0)))
        player.prepare()
        player.play()
    }

    private companion object {
        val ShortSpeech: AudioAttributes = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build()
    }
}
