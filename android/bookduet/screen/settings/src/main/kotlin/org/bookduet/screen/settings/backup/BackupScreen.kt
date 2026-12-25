package org.bookduet.screen.settings.backup

import android.icu.text.DateFormat
import android.icu.text.RelativeDateTimeFormatter
import android.icu.text.RelativeDateTimeFormatter.AbsoluteUnit
import android.icu.text.RelativeDateTimeFormatter.Direction
import android.icu.util.ULocale
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Date
import org.bookduet.screen.settings.R
import org.bookduet.ui.ActionRow
import org.bookduet.ui.GoRow
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.PlainRow
import org.bookduet.ui.R as UiR
import org.bookduet.ui.SureSheet
import org.bookduet.ui.SwitchRow

data class BackupNow(
    val onServer: Boolean,
    /** Whether there is a server that can keep it. */
    val server: Boolean,
    /** In milliseconds since 1970; 0 for never. */
    val last: Long,
    val now: Instant,
    val zone: ZoneId,
    /** When the copy on the server was made, if there is one. */
    val serverCopy: Long? = null,
    /** The copy the reader chose and hasn't yet agreed to bring back. */
    val chosen: CopySeen? = null,
    val busy: Boolean = false,
    /** Another phone's copy is on the server, and the night's one waits. */
    val waitsFor: Theirs? = null
)

/** Whose copy is on the server: one that may be replaced, or one that this app is too old for. */
enum class Theirs { Known, TooNew }

/** What can be done here. */
class BackupActions(
    val onServer: (Boolean) -> Unit,
    val onSave: () -> Unit,
    val onChoose: () -> Unit,
    val onChooseServer: () -> Unit,
    val onReplace: () -> Unit,
    val onSure: () -> Unit,
    val onNotSure: () -> Unit
)

@Composable
fun BackupScreen(now: BackupNow, does: BackupActions, onBack: () -> Unit) {
    Page("H8", stringResource(R.string.backup), onBack) {
        item {
            SwitchRow(
                stringResource(R.string.backup_server),
                now.onServer,
                does.onServer,
                text = stringResource(if (now.server) R.string.backup_nightly else R.string.backup_nightly_later),
                icon = UiR.drawable.ic_library
            )
        }
        if (now.onServer && now.waitsFor != null) item { Waits(now.waitsFor, does.onReplace) }
        if (now.busy) {
            item { PlainRow(stringResource(R.string.backup_busy), icon = UiR.drawable.ic_clock) }
        } else {
            item {
                val text = stringResource(R.string.backup_save_text)
                GoRow(stringResource(R.string.backup_save), does.onSave, text = text, icon = UiR.drawable.ic_folder)
                GoRow(stringResource(R.string.backup_restore), does.onChoose, icon = UiR.drawable.ic_import)
            }
            if (now.serverCopy != null) {
                item {
                    val text = stringResource(R.string.backup_from, momentText(now.serverCopy, now.now, now.zone))
                    val title = stringResource(R.string.backup_restore_server)
                    GoRow(title, does.onChooseServer, text = text, icon = UiR.drawable.ic_download)
                }
            }
        }
        item {
            val last = if (now.last == 0L) {
                stringResource(R.string.backup_none)
            } else {
                stringResource(R.string.backup_last, momentText(now.last, now.now, now.zone))
            }
            Note(stringResource(R.string.backup_without, last))
        }
    }
    now.chosen?.let { seen ->
        val books = pluralStringResource(R.plurals.backup_books, seen.counts.books, seen.counts.books)
        val notes = pluralStringResource(R.plurals.backup_notes, seen.counts.notes, seen.counts.notes)
        val from = momentText(seen.madeAt, now.now, now.zone)
        SureSheet(
            stringResource(R.string.backup_sure),
            stringResource(R.string.backup_sure_text, from, books, notes),
            stringResource(R.string.backup_sure_yes),
            does.onSure,
            does.onNotSure
        )
    }
}

/** Says why there is no nightly copy, and asks before the other one goes: it may be all that is left of a phone. */
@Composable
private fun Waits(theirs: Theirs, onReplace: () -> Unit) {
    if (theirs == Theirs.TooNew) {
        return PlainRow(
            stringResource(R.string.backup_theirs_new),
            text = stringResource(R.string.backup_theirs_new_text),
            icon = UiR.drawable.ic_clock
        )
    }
    var asking by rememberSaveable { mutableStateOf(false) }
    val replace = stringResource(R.string.backup_replace)
    ActionRow(
        replace,
        { asking = true },
        text = stringResource(R.string.backup_theirs_text),
        icon = UiR.drawable.ic_clock
    )
    if (asking) {
        SureSheet(
            stringResource(R.string.backup_replace_sure),
            stringResource(R.string.backup_replace_text),
            replace,
            onReplace
        ) { asking = false }
    }
}

/** "today, 03:10", "yesterday, 21:00", then "3 December 2026, 21:00". */
@Composable
private fun momentText(at: Long, now: Instant, zone: ZoneId): String {
    val context = LocalContext.current
    val clock = android.text.format.DateFormat.getTimeFormat(context)
        .apply { timeZone = java.util.TimeZone.getTimeZone(zone) }
    val locale = LocalLocale.current.platformLocale
    val day = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
    val relative = RelativeDateTimeFormatter.getInstance(ULocale.forLocale(locale))
    val said = when (ChronoUnit.DAYS.between(day, LocalDate.ofInstant(now, zone))) {
        0L -> relative.format(Direction.THIS, AbsoluteUnit.DAY)
        1L -> relative.format(Direction.LAST, AbsoluteUnit.DAY)
        else -> DateFormat.getDateInstance(DateFormat.LONG, locale)
            .apply { timeZone = android.icu.util.TimeZone.getTimeZone(zone.id) }.format(Date(at))
    }
    return stringResource(R.string.backup_moment, said, clock.format(Date(at)))
}
