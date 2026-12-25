package org.bookduet.screen.reader

import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.TimeZone
import org.bookduet.library.sync.Checked
import org.bookduet.screen.reader.book.BookNow
import org.bookduet.screen.reader.book.Length
import org.bookduet.screen.reader.book.isTwinOf
import org.bookduet.screen.reader.book.within
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.bookduet.ui.LinkText
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.PlainRow
import org.bookduet.ui.R as UiR
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText
import org.bookduet.ui.dayText
import org.bookduet.ui.lengthText

/** E9 */
@Composable
internal fun DevicesScreen(now: DevicesNow, checked: Checked?, act: DevicesDo) =
    Page("E9", stringResource(R.string.your_devices), act.back) {
        item { Check(now, checked, act.check) }
        item {
            val mine = now.mine
            val here = when {
                mine == null -> stringResource(R.string.not_opened_here)
                now.reading -> stringResource(
                    R.string.and_then,
                    whereIs(mine, now),
                    stringResource(R.string.this_moment)
                )
                else -> stringResource(R.string.and_then, whereIs(mine, now), whenWas(mine.seenAt, now.today))
            }
            PlainRow(
                stringResource(R.string.this_phone),
                Modifier.clickable(role = Role.Button) { act.go(null) },
                here,
                UiR.drawable.ic_phone
            )
        }
        items(now.others.size) { Device(now.others[it], now) { act.go(now.others[it]) } }
        if (now.others.isNotEmpty() || checked == Checked.Answered) item {
            Note(
                when {
                    now.others.isEmpty() -> stringResource(R.string.no_other_device)
                    now.book.page != null -> stringResource(R.string.way_back_note, now.book.page ?: 1)
                    else -> stringResource(R.string.way_back_note_plain)
                }
            )
        }
    }

@Composable
private fun Check(now: DevicesNow, checked: Checked?, onCheck: () -> Unit) {
    val since = now.checkedAt?.let { (now.today.toInstant().toEpochMilli() - it) / Minute }
    val last = if (since == null || since < 1) null else stringResource(R.string.checked, duration(since.toInt()))
    val said = when (checked) {
        null -> stringResource(R.string.checking_devices)
        Checked.Answered -> stringResource(R.string.checked_now)
        Checked.NoServer -> stringResource(R.string.no_place_keeper)
        Checked.NoAnswer -> listOfNotNull(
            stringResource(R.string.devices_no_answer),
            stringResource(R.string.devices_before).takeIf { now.others.isNotEmpty() },
            last
        ).joinToString(" ")
    }
    Row(
        Modifier.fillMaxWidth().padding(start = Side, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SoftText(said, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite })
        LinkText(stringResource(R.string.check_again), onCheck)
    }
}

@Composable
private fun Device(place: Place, now: DevicesNow, onGo: () -> Unit) {
    val name = place.deviceName?.ifBlank { null }
    val title = if (place.kind == PlaceKind.Audio) {
        stringResource(R.string.audiobook_on, name ?: stringResource(R.string.another_device))
    } else {
        name ?: stringResource(R.string.some_device)
    }
    val icon = when {
        place.kind == PlaceKind.Audio -> UiR.drawable.ic_headphones
        place.device == Web -> UiR.drawable.ic_globe
        else -> UiR.drawable.ic_book
    }
    PlainRow(
        title,
        Modifier.clickable(role = Role.Button, onClick = onGo),
        stringResource(R.string.and_then, whereIs(place, now), whenWas(place.seenAt, now.today)),
        icon
    ) {
        Text(
            stringResource(R.string.go),
            Modifier.padding(horizontal = 12.dp),
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.labelLarge
        )
    }
}

/** "Page 41", or "1 h 58 min, about page 44". */
@Composable
private fun whereIs(place: Place, now: DevicesNow): String {
    val page = pageOf(place, now.book)
    if (place.kind == PlaceKind.Text) {
        return page?.let { stringResource(R.string.page_number, it) }
            ?: stringResource(R.string.percent, percentOf(place.fraction))
    }
    val time = place.at.toLongOrNull()?.let { lengthText((it / Minute).toInt()) }
        ?: stringResource(R.string.percent, percentOf(place.fraction))
    if (page == null || !now.hasText) return time
    // Known to the word when the server runs text and recording side by side.
    val exact = now.others.any { it.kind == PlaceKind.Text && it.at.isNotEmpty() && it.isTwinOf(place) }
    return stringResource(
        R.string.and_then,
        time,
        stringResource(if (exact) R.string.at_page else R.string.about_page, page)
    )
}

/** A page of this phone's edition, as well as that is known. */
private fun pageOf(place: Place, now: BookNow): Int? = when {
    place.kind == PlaceKind.Audio && place.page != null -> place.page
    now.length != null -> now.length.page(
        if (place.kind == PlaceKind.Audio) now.chapters.within(place.chapter, place.fraction) else place.fraction
    )
    else -> place.page ?: now.book?.work?.pages?.let { Length(0, it).page(place.fraction) }
}

/** "yesterday 22:10", "Monday", "3 December" */
@Composable
private fun whenWas(at: Long, today: ZonedDateTime): String {
    val then = Instant.ofEpochMilli(at).atZone(today.zone)
    val time = DateFormat.getTimeFormat(LocalContext.current)
        .apply { timeZone = TimeZone.getTimeZone(today.zone) }.format(at)
    val days = ChronoUnit.DAYS.between(then.toLocalDate(), today.toLocalDate())
    return when {
        today.toInstant().toEpochMilli() - at < Minute -> stringResource(R.string.this_moment)
        days == 0L -> stringResource(R.string.today_time, time)
        days == 1L -> stringResource(R.string.yesterday_time, time)
        days < Week -> then.dayOfWeek.getDisplayName(TextStyle.FULL, LocalConfiguration.current.locales[0])
        else -> dayText(at, today.toLocalDate())
    }
}

/** What our server calls whoever reads in the browser. */
private const val Web = "web"
private const val Minute = 60_000
private const val Week = 7
