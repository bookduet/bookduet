package org.bookduet.screen.book

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import org.bookduet.ui.ActionRow
import org.bookduet.ui.GoRow
import org.bookduet.ui.R as UiR
import org.bookduet.ui.SheetContent

/** D6. What can't be done with this book isn't there. */
@Composable
fun BookMenu(state: BookState, taps: MenuTaps) {
    val reading = state.book.reading
    SheetContent("D6", null) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            GoRow(
                stringResource(R.string.check_devices),
                taps.onDevices,
                text = state.checkedAt?.let { stringResource(R.string.last_checked, agoText(it, state.now)) },
                icon = UiR.drawable.ic_clock
            )
            GoRow(stringResource(R.string.add_to_list), taps.onAddToList, icon = UiR.drawable.ic_bookmark)
            if (state.book.finished) {
                ActionRow(
                    stringResource(R.string.mark_unfinished),
                    { taps.onFinish(false) },
                    icon = UiR.drawable.ic_check
                )
            } else {
                ActionRow(stringResource(R.string.mark_finished), { taps.onFinish(true) }, icon = UiR.drawable.ic_check)
            }
            GoRow(stringResource(R.string.my_time), taps.onTime, icon = UiR.drawable.ic_chart)
            GoRow(stringResource(R.string.other_editions), taps.onEditions, icon = UiR.drawable.ic_book)
            if (reading?.notMyTaste == true) {
                ActionRow(stringResource(R.string.my_taste), { taps.onRefuse(false) }, icon = UiR.drawable.ic_person)
            } else {
                ActionRow(
                    stringResource(R.string.not_my_taste),
                    { taps.onRefuse(true) },
                    text = stringResource(R.string.not_suggested_from),
                    icon = UiR.drawable.ic_person
                )
            }
            if (state.fetched.isNotEmpty()) {
                ActionRow(
                    stringResource(R.string.remove_from_phone),
                    taps.onRemove,
                    text = stringResource(R.string.stays_on_server),
                    icon = UiR.drawable.ic_close
                )
            }
        }
    }
}

/** "2 min ago" */
private fun agoText(at: Long, now: Long) = DateUtils.getRelativeTimeSpanString(
    at,
    now,
    DateUtils.MINUTE_IN_MILLIS,
    DateUtils.FORMAT_ABBREV_RELATIVE
).toString()
