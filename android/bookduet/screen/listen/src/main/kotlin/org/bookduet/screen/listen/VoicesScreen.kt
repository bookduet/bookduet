package org.bookduet.screen.listen

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import java.util.Locale
import org.bookduet.library.ReadingVoice
import org.bookduet.library.VoicesFor
import org.bookduet.ui.Chips
import org.bookduet.ui.GoRow
import org.bookduet.ui.Heading
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.R as UiR
import org.bookduet.ui.RadioRow
import org.bookduet.ui.Segments

/** The voices for [language], one of the [languages] of the reader's books. */
@Composable
fun VoicesScreen(
    languages: List<String>,
    language: String,
    onLanguage: (String) -> Unit,
    voices: VoicesFor,
    onChoose: (ReadingVoice) -> Unit,
    onHear: (ReadingVoice) -> Unit,
    onMore: () -> Unit,
    onBack: () -> Unit
) {
    Page("H11", stringResource(R.string.voices), onBack) {
        item {
            if (languages.size in 2..MostSegments) {
                Segments(languages, language, { languageName(it) }, onLanguage)
            } else {
                Chips(languages, setOf(language), { languageName(it) }, onLanguage)
            }
        }
        if (voices.onServer.isNotEmpty()) {
            item { Heading(stringResource(R.string.on_my_server)) }
            items(voices.onServer.size) { index ->
                val voice = voices.onServer[index]
                VoiceRow(voice.name, voice.about, voice, voices.chosen, onChoose, onHear)
            }
        }
        item { Heading(stringResource(R.string.on_this_phone)) }
        if (voices.all && voices.onPhone.isEmpty()) item { Note(stringResource(R.string.no_phone_voice)) }
        items(voices.onPhone.size) { index ->
            val voice = voices.onPhone[index]
            VoiceRow(phoneVoiceName(index), stringResource(aboutVoice(voice)), voice, voices.chosen, onChoose, onHear)
        }
        item {
            GoRow(
                stringResource(R.string.more_phone_voices),
                onMore,
                text = stringResource(R.string.android_settings),
                icon = UiR.drawable.ic_download
            )
        }
    }
}

/** Whether a voice of the phone needs a connection, and may have one. */
internal fun aboutVoice(voice: ReadingVoice.OnPhone): Int = when {
    voice.offline -> R.string.listen_offline
    voice.allowed -> R.string.online_allowed
    else -> R.string.online_off
}

@Composable
private fun VoiceRow(
    name: String,
    about: String?,
    voice: ReadingVoice,
    chosen: ReadingVoice?,
    onChoose: (ReadingVoice) -> Unit,
    onHear: (ReadingVoice) -> Unit
) = RadioRow(name, voice.id == chosen?.id, {
    onChoose(voice)
}, text = about) { Hear(voice.hasSample) { onHear(voice) } }

@Composable
private fun phoneVoiceName(index: Int) = stringResource(R.string.phone_voice_number, index + 1)

/** A language in its own words: "Русский", "English". */
internal fun languageName(language: String): String {
    val own = Locale.forLanguageTag(language)
    return own.getDisplayLanguage(own).replaceFirstChar { it.titlecase(own) }
}

private const val MostSegments = 4
