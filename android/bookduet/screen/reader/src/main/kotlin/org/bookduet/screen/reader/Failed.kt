package org.bookduet.screen.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.bookduet.nav.Go
import org.bookduet.nav.To
import org.bookduet.screen.reader.book.BookNow
import org.bookduet.screen.reader.file.Why
import org.bookduet.store.isAudio
import org.bookduet.ui.EmptyScreen
import org.bookduet.ui.MainButton
import org.bookduet.ui.R as UiR
import org.bookduet.ui.Side
import org.bookduet.ui.SoftButton
import org.bookduet.ui.TopBar
import org.bookduet.ui.besideCutoutAndBars

/** Why the book doesn't open, and what the reader can do. */
@Composable
internal fun FailedToOpen(why: Why, now: BookNow, go: Go, onTry: () -> Unit) {
    val book = now.book
    val work = book?.work?.id
    Surface(Modifier.fillMaxSize()) {
        Column {
            TopBar(book?.work?.title.orEmpty(), go::back)
            EmptyScreen(
                UiR.drawable.ic_alert,
                stringResource(titleOf(why)),
                stringResource(textOf(why)),
                Modifier.weight(1f)
            )
            Column(Modifier.besideCutoutAndBars().padding(Side), Arrangement.spacedBy(8.dp)) {
                val copy = now.copy
                when (why) {
                    Why.Gone, Why.NoAnswer -> MainButton(stringResource(R.string.try_again), onTry)
                    Why.Protected -> if (copy != null) {
                        MainButton(
                            stringResource(R.string.what_to_do),
                            { go.to(To.ProtectedFile(copy.source, copy.key)) }
                        )
                    }
                    Why.OnlyAudio -> if (work != null) {
                        MainButton(stringResource(R.string.listen), { go.instead(To.Player(work)) })
                    }
                    else -> Unit
                }
                if (work != null && book.copies.count { !it.isAudio } > 1) {
                    SoftButton(stringResource(R.string.other_copy), { go.to(To.Editions(work)) })
                }
            }
        }
    }
}

private fun titleOf(why: Why) = when (why) {
    Why.Gone -> R.string.gone
    Why.NoAnswer -> R.string.read_no_answer
    Why.Protected -> R.string.is_protected
    Why.Damaged -> R.string.damaged
    Why.Rar, Why.Kfx, Why.Unknown -> R.string.unknown_kind
    Why.OnlyAudio -> R.string.only_audio
    Why.OldWebView -> R.string.old_web_view
}

private fun textOf(why: Why) = when (why) {
    Why.Gone -> R.string.gone_text
    Why.NoAnswer -> R.string.read_no_answer_text
    Why.Protected -> R.string.is_protected_text
    Why.Damaged -> R.string.damaged_text
    Why.Rar -> R.string.rar_text
    Why.Kfx -> R.string.kfx_text
    Why.Unknown -> R.string.unknown_kind_text
    Why.OnlyAudio -> R.string.only_audio_text
    Why.OldWebView -> R.string.old_web_view_text
}
