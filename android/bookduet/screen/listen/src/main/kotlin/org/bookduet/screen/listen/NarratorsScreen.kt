package org.bookduet.screen.listen

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.bookduet.library.ReadingVoice
import org.bookduet.library.Voice
import org.bookduet.library.WhySilent
import org.bookduet.ui.LinkText
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.RadioRow
import org.bookduet.ui.ScoreBadge
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText
import org.bookduet.ui.countText

/** What readers think of a narration, apart from the book. */
data class NarrationScore(val stars: Double, val ratings: Int)

/** Who can read a book, or could if one bought it. */
data class NarratorsLook(
    val title: String,
    val yours: List<Yours>,
    val inShops: List<InShop>,
    val fromServer: Boolean,
    val fromPhone: Boolean,
    /** Why the voice of the phone can't read it. Null when it can, or when that isn't known yet. */
    val silent: WhySilent?,
    val chosen: Voice?,
    /** The voice of the phone that would read, when that is known. */
    val phoneVoice: ReadingVoice.OnPhone? = null
) {
    /** One of the reader's own copies. */
    data class Yours(
        val voice: Voice.Narrator,
        val narrator: String?,
        val minutes: Int?,
        val onPhone: Boolean,
        val score: NarrationScore?
    )

    data class InShop(
        val narrator: String,
        val minutes: Int?,
        val shop: String,
        val address: String,
        val score: NarrationScore?
    )
}

@Composable
fun NarratorsScreen(
    look: NarratorsLook,
    onChoose: (Voice) -> Unit,
    onTry: () -> Unit,
    onBuy: (NarratorsLook.InShop) -> Unit,
    onBack: () -> Unit
) {
    Page("D4", stringResource(R.string.listen_with), onBack) {
        item { SoftText(look.title, Modifier.padding(horizontal = Side)) }
        items(look.yours.size) { index ->
            val one = look.yours[index]
            RadioRow(
                one.narrator ?: stringResource(R.string.audiobook),
                look.chosen == one.voice,
                { onChoose(one.voice) },
                text = whereText(
                    one.minutes,
                    stringResource(if (one.onPhone) R.string.where_phone else R.string.your_server)
                ),
                below = { NarrationBadge(one.score) }
            )
        }
        items(look.inShops.size) { index ->
            val one = look.inShops[index]
            RadioRow(
                one.narrator,
                false,
                { onBuy(one) },
                text = whereText(one.minutes, one.shop),
                below = { NarrationBadge(one.score) }
            ) { LinkText(stringResource(R.string.buy), { onBuy(one) }) }
        }
        if (look.fromServer) {
            item {
                RadioRow(
                    stringResource(R.string.ai_voice),
                    look.chosen is Voice.Server,
                    onTry,
                    text = stringResource(R.string.made_on_server)
                ) { LinkText(stringResource(R.string.try_it), onTry) }
            }
        }
        if (look.fromPhone) {
            item {
                RadioRow(
                    stringResource(R.string.phone_voice),
                    look.chosen == Voice.Phone,
                    { onChoose(Voice.Phone) },
                    text = stringResource(
                        look.phoneVoice?.takeUnless { it.offline }?.let(::aboutVoice) ?: R.string.always_offline
                    )
                )
            }
        }
        item {
            val nobody = look.silent?.takeIf { look.yours.isEmpty() && !look.fromServer }
            Note(stringResource(nobody?.text ?: R.string.narration_note))
        }
    }
}

@Composable
private fun whereText(minutes: Int?, where: String) =
    if (minutes == null) where else stringResource(R.string.length_where, lengthText(minutes), where)

@Composable
private fun NarrationBadge(score: NarrationScore?) {
    if (score == null) return
    ScoreBadge(
        score.stars,
        Modifier.padding(top = 4.dp),
        stringResource(R.string.narration_ratings, countText(score.ratings))
    )
}
