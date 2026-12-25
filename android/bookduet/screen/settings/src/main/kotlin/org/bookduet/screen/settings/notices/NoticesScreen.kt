package org.bookduet.screen.settings.notices

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import org.bookduet.library.Choice
import org.bookduet.library.Choices
import org.bookduet.screen.settings.R
import org.bookduet.ui.GoRow
import org.bookduet.ui.MainButton
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.R as UiR
import org.bookduet.ui.SheetContent
import org.bookduet.ui.Side
import org.bookduet.ui.SwitchRow
import org.bookduet.ui.ValueRow

/** Every kind there is. */
internal val EveryNotice = with(NoticeChoices) { listOf(NextInSeries, NewByAuthors, GetsAudio, Choices.Remind, Ready) }

@Composable
fun NoticesScreen(
    now: NoticesNow,
    onChange: (Choice<Boolean>, Boolean) -> Unit,
    onTime: (Int) -> Unit,
    onAllow: () -> Unit,
    onBack: () -> Unit
) {
    var choosing by rememberSaveable { mutableStateOf(false) }

    @Composable
    fun Row(kind: Choice<Boolean>, title: Int, icon: Int, text: String? = null) =
        SwitchRow(stringResource(title), kind in now.on, { onChange(kind, it) }, text = text, icon = icon)

    /** Why nothing would come, said only to who wants it. */
    @Composable
    fun serverFor(kind: Choice<Boolean>) =
        if (kind in now.on && !now.server) stringResource(R.string.notices_server) else null

    Page("H5", stringResource(R.string.notices), onBack) {
        if (!now.allowed && now.on.isNotEmpty()) {
            item {
                val text = stringResource(R.string.notices_allow_text)
                GoRow(stringResource(R.string.notices_allow), onAllow, text = text, icon = UiR.drawable.ic_alert)
            }
        }
        item {
            val kind = NoticeChoices.NextInSeries
            val text = serverFor(kind) ?: stringResource(R.string.notices_series_text)
            Row(kind, R.string.notices_series, UiR.drawable.ic_library, text)
        }
        item {
            val kind = NoticeChoices.NewByAuthors
            val none = if (kind in now.on && now.followed == 0) stringResource(R.string.notices_follow_none) else null
            Row(kind, R.string.notices_authors, UiR.drawable.ic_person, serverFor(kind) ?: none)
        }
        item {
            val kind = NoticeChoices.GetsAudio
            Row(kind, R.string.notices_audio, UiR.drawable.ic_headphones, serverFor(kind))
        }
        item { Row(Choices.Remind, R.string.notices_remind, UiR.drawable.ic_clock, timeText(now.remindAt)) }
        // The news of the day comes at the same time.
        if ((now.on - NoticeChoices.Ready).isNotEmpty()) {
            item { ValueRow(stringResource(R.string.notices_time), timeText(now.remindAt), { choosing = true }) }
        }
        item { Row(NoticeChoices.Ready, R.string.notices_ready, UiR.drawable.ic_download) }
        item { Note(stringResource(R.string.notices_calm)) }
    }
    if (choosing) TimeSheet(now.remindAt, onTime, onClose = { choosing = false })
}

data class NoticesNow(
    val on: Set<Choice<Boolean>>,
    /** In minutes since midnight. */
    val remindAt: Int,
    /** Whether Android lets the app notify. */
    val allowed: Boolean,
    /** Whether a server is connected that knows of new books. */
    val server: Boolean,
    val followed: Int
)

@Composable
private fun timeText(minutes: Int): String {
    val hours = if (DateFormat.is24HourFormat(LocalContext.current)) "Hm" else "hma"
    val locale = LocalLocale.current.platformLocale
    val pattern = DateFormat.getBestDateTimePattern(locale, hours)
    return DateTimeFormatter.ofPattern(pattern, locale).format(
        LocalTime.of(
            minutes / MinutesInHour,
            minutes % MinutesInHour
        )
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeSheet(minutes: Int, onTime: (Int) -> Unit, onClose: () -> Unit) {
    val time = rememberTimePickerState(minutes / MinutesInHour, minutes % MinutesInHour)
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        SheetContent("H13", stringResource(R.string.notices_time)) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Side),
                Arrangement.spacedBy(8.dp),
                Alignment.CenterHorizontally
            ) {
                TimePicker(time)
                MainButton(stringResource(R.string.notices_time_done), {
                    onTime(time.hour * MinutesInHour + time.minute)
                    onClose()
                })
            }
        }
    }
}

private const val MinutesInHour = 60
