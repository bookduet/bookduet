package org.bookduet.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.util.Locale

/** What [PlayButtons] show. [back] and [forward] are seconds. */
data class PlayLook(
    val speed: Double,
    val paused: Boolean,
    val back: Int,
    val forward: Int,
    /** Until the sound is open its place isn't known, so there is nowhere to skip from. */
    val canSkip: Boolean,
    /** The sleep timer runs. */
    val stopsByItself: Boolean = false
)

interface PlayTaps {
    fun speed()
    fun skip(seconds: Int)
    fun playOrPause()
    fun sleepTimer()
}

/** The five buttons of everything that is heard. */
@Composable
fun PlayButtons(look: PlayLook, taps: PlayTaps, modifier: Modifier = Modifier, playSize: Dp = 72.dp) {
    Row(modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        TextButton(taps::speed) { Text(speedText(look.speed)) }
        Skip(stringResource(R.string.back_by, look.back), stringResource(R.string.skip_back), look.canSkip) {
            taps.skip(-look.back)
        }
        FilledIconButton(taps::playOrPause, Modifier.size(playSize)) {
            Icon(
                painterResource(if (look.paused) R.drawable.ic_play else R.drawable.ic_pause),
                stringResource(if (look.paused) R.string.play else R.string.pause),
                Modifier.size(playSize / 2)
            )
        }
        Skip(stringResource(R.string.forward_by, look.forward), stringResource(R.string.skip_forward), look.canSkip) {
            taps.skip(look.forward)
        }
        val on = stringResource(R.string.on)
        IconButton(taps::sleepTimer, Modifier.semantics { if (look.stopsByItself) stateDescription = on }) {
            Icon(
                painterResource(R.drawable.ic_moon),
                stringResource(R.string.sleep_timer),
                tint = if (look.stopsByItself) MaterialTheme.colorScheme.primary else LocalContentColor.current
            )
        }
    }
}

@Composable
private fun Skip(text: String, says: String, enabled: Boolean, onClick: () -> Unit) {
    TextButton(onClick, Modifier.semantics { onClick(says, null) }, enabled) {
        Text(text, style = MaterialTheme.typography.titleLarge, maxLines = 1)
    }
}

@Composable
fun speedText(speed: Double): String = stringResource(R.string.speed, speedNumber(speed))

/** "1.0", and "1.25" where a tenth isn't fine enough. */
internal fun speedNumber(speed: Double): String {
    val hundredths = Math.round(speed * Hundred)
    return String.format(Locale.getDefault(), if (hundredths % Ten == 0L) "%.1f" else "%.2f", hundredths / Hundred)
}

private const val Hundred = 100.0
private const val Ten = 10L
