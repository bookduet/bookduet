package org.bookduet.screen.listen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import org.bookduet.library.ListenChoices
import org.bookduet.library.ListenChoices.Reader
import org.bookduet.ui.ChoiceSheet
import org.bookduet.ui.GoRow
import org.bookduet.ui.Heading
import org.bookduet.ui.IconAction
import org.bookduet.ui.Page
import org.bookduet.ui.R as UiR
import org.bookduet.ui.RadioRow
import org.bookduet.ui.SwitchRow
import org.bookduet.ui.ValueRow
import org.bookduet.ui.speedText

/** The settings for listening. [languages] are those of the reader's books, each named in itself. */
data class ListeningLook(
    val speed: Double = 1.0,
    val back: Int = 15,
    val forward: Int = 15,
    val sleep: Int = ListenChoices.EndOfChapter,
    val stepBack: Boolean = true,
    val server: Boolean = false,
    val reader: Reader = Reader.Server,
    val languages: List<String> = emptyList(),
    val samples: Set<Reader> = emptySet()
)

interface ListeningTaps {
    fun back()
    fun speed()
    fun skipBack(seconds: Int)
    fun skipForward(seconds: Int)
    fun sleep()
    fun stepBack(on: Boolean)
    fun reader(reader: Reader)
    fun addServer()
    fun hear(reader: Reader)
    fun voices()
}

private enum class Skip { Back, Forward }

@Composable
fun ListeningScreen(look: ListeningLook, taps: ListeningTaps) {
    var asked by rememberSaveable { mutableStateOf<Skip?>(null) }
    Page("H4", stringResource(R.string.listening), taps::back) {
        item { ValueRow(stringResource(R.string.speed_title), speedText(look.speed), taps::speed) }
        item {
            val value = stringResource(R.string.seconds_short, look.back)
            ValueRow(stringResource(R.string.skip_back), value, { asked = Skip.Back })
        }
        item {
            val value = stringResource(R.string.seconds_short, look.forward)
            ValueRow(stringResource(R.string.skip_forward), value, { asked = Skip.Forward })
        }
        item { ValueRow(stringResource(R.string.sleep_timer), sleepName(look.sleep), taps::sleep) }
        item {
            SwitchRow(stringResource(R.string.step_back), look.stepBack, taps::stepBack, icon = UiR.drawable.ic_clock)
        }
        item { Heading(stringResource(R.string.read_aloud_with)) }
        item { ServerReader(look, taps) }
        item {
            RadioRow(
                stringResource(R.string.phone_voice),
                !look.server || look.reader == Reader.Phone,
                { taps.reader(Reader.Phone) },
                text = stringResource(R.string.works_offline)
            ) { Hear(Reader.Phone in look.samples) { taps.hear(Reader.Phone) } }
        }
        item {
            GoRow(
                stringResource(R.string.choose_voices),
                taps::voices,
                text = look.languages.joinToString().ifEmpty { null },
                icon = UiR.drawable.ic_voice
            )
        }
    }
    asked?.let { skip ->
        ChoiceSheet(
            stringResource(if (skip == Skip.Back) R.string.skip_back else R.string.skip_forward),
            ListenChoices.Skips,
            if (skip == Skip.Back) look.back else look.forward,
            { pluralStringResource(R.plurals.seconds, it, it) },
            if (skip == Skip.Back) taps::skipBack else taps::skipForward,
            { asked = null }
        )
    }
}

/** Without a server that makes voices, choosing it leads to adding one. */
@Composable
private fun ServerReader(look: ListeningLook, taps: ListeningTaps) {
    RadioRow(
        stringResource(R.string.ai_voice_on_server),
        look.server && look.reader == Reader.Server,
        { if (look.server) taps.reader(Reader.Server) else taps.addServer() },
        text = stringResource(if (look.server) R.string.best_quality else R.string.needs_server)
    ) { Hear(Reader.Server in look.samples) { taps.hear(Reader.Server) } }
}

@Composable
internal fun Hear(there: Boolean, onHear: () -> Unit) {
    if (there) IconAction(UiR.drawable.ic_play, stringResource(R.string.hear_it), onHear)
}
