package org.bookduet.screen.listen

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.util.Locale
import org.bookduet.library.FreeBook
import org.bookduet.library.ReadingVoice
import org.bookduet.library.Voice
import org.bookduet.library.WhySilent
import org.bookduet.library.minutes
import org.bookduet.server.Offer
import org.bookduet.ui.Heading
import org.bookduet.ui.LinkText
import org.bookduet.ui.MainButton
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.RadioRow
import org.bookduet.ui.ScoreBadge
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText
import org.bookduet.ui.countText

/** What readers think of a narration, apart from the book. */
data class NarrationScore(val stars: Double, val ratings: Int)

/** Who can read a book, or could if one got it. */
data class NarratorsLook(
    val title: String,
    /** Of the book: "en". */
    val language: String,
    val country: String,
    val hasText: Boolean = true,
    val yours: List<Yours> = emptyList(),
    val free: List<FreeBook> = emptyList(),
    /** What readers think of narrations that a shop has. */
    val inShops: List<InShop> = emptyList(),
    /** The other shops. */
    val shops: List<Offer> = emptyList(),
    /** When the prices were these, if that wasn't now. */
    val pricesFrom: Long? = null,
    val today: LocalDate = LocalDate.EPOCH,
    val ai: AiVoice = AiVoice.Unknown,
    /** Whether the phone can read it. False also as long as that isn't known. */
    val fromPhone: Boolean = false,
    /** Why the voice of the phone can't read it. Null when it can, or when that isn't known yet. */
    val silent: WhySilent? = null,
    val chosen: Voice? = null,
    /** The voice of the phone that would read, when that is known. */
    val phoneVoice: ReadingVoice.OnPhone? = null
) {
    /** One of the reader's own copies. */
    data class Yours(
        val voice: Voice.Narrator,
        val narrator: String?,
        val minutes: Int?,
        val place: Place,
        val score: NarrationScore?
    )

    sealed interface Place {
        data object Phone : Place
        data object Server : Place

        /** A free library, by its name. */
        data class Free(val name: String) : Place
    }

    data class InShop(val narrator: String, val minutes: Int?, val offer: Offer, val score: NarrationScore)

    /** The voices of the reader's server, for this book. */
    sealed interface AiVoice {
        data object Unknown : AiVoice
        data class Ready(val voice: Voice.Server, val name: String) : AiVoice

        /** [saved] chapters can still be heard, one by one. */
        data class No(val why: Why, val saved: Int = 0) : AiVoice
    }

    enum class Why(@StringRes val text: Int) {
        NoServer(R.string.ai_needs_server),

        /** Not for the language of the book. */
        NoVoice(R.string.ai_no_voice),

        /** The server doesn't have the text, or can't read it. */
        NoText(R.string.ai_no_text),
        Away(R.string.ai_server_away)
    }

    /** Whether [chosen] can begin. The voice of a server can't before the server has answered. */
    val canListen: Boolean get() = chosen != null && (chosen !is Voice.Server || ai is AiVoice.Ready)

    /** The reason is the book itself: no other voice would do better. */
    val mute: WhySilent?
        get() = silent?.takeIf { ai !is AiVoice.Ready && it != WhySilent.NoVoice && it != WhySilent.OnlineVoice }
}

interface NarratorsTaps {
    fun choose(voice: Voice)
    fun aiVoice()

    /** What to do about [why] there is no AI voice. */
    fun how(why: NarratorsLook.Why)
    fun get(reading: FreeBook)
    fun shop(offer: Offer)
    fun country()
    fun listen()
    fun back()
}

/** D4, D15 when none of the audiobooks is the reader's, D16 when one of them is free, and D17 without an AI voice. */
@Composable
fun NarratorsScreen(look: NarratorsLook, taps: NarratorsTaps) {
    val all = rememberElsewhere()
    val code = when {
        look.yours.isNotEmpty() -> "D4"
        look.free.isNotEmpty() -> "D16"
        look.ai is NarratorsLook.AiVoice.No -> "D17"
        else -> "D15"
    }
    val listen = stringResource(R.string.listen_now)
    Page(
        code,
        stringResource(R.string.listen_with),
        taps::back,
        bottom = { MainButton(listen, taps::listen, enabled = look.canListen) }
    ) {
        item { SoftText(look.title, Modifier.padding(horizontal = Side)) }
        items(look.yours.size) { YoursRow(look.yours[it], look.chosen, taps) }
        elsewhere(look, all, taps)
        val alone = with(look) { yours.isEmpty() && free.isEmpty() && inShops.isEmpty() && shops.isEmpty() }
        item { Heading(stringResource(if (alone) R.string.voice else R.string.or_a_voice)) }
        val mute = look.mute
        if (mute != null) {
            item { Note(stringResource(mute.text)) }
        } else {
            item { AiVoiceRow(look, taps) }
            item { PhoneVoiceRow(look, taps) }
        }
        if (look.inShops.isNotEmpty() || look.yours.any { it.score != null }) {
            item { Note(stringResource(R.string.narration_note)) }
        }
    }
}

@Composable
private fun YoursRow(one: NarratorsLook.Yours, chosen: Voice?, taps: NarratorsTaps) {
    val where = when (val place = one.place) {
        NarratorsLook.Place.Phone -> stringResource(R.string.where_phone)
        NarratorsLook.Place.Server -> stringResource(R.string.your_server)
        is NarratorsLook.Place.Free -> place.name
    }
    RadioRow(
        one.narrator ?: stringResource(R.string.audiobook),
        chosen == one.voice,
        { taps.choose(one.voice) },
        text = whereText(one.minutes, where),
        below = { NarrationBadge(one.score) }
    )
}

@Composable
private fun AiVoiceRow(look: NarratorsLook, taps: NarratorsTaps) {
    val title = stringResource(R.string.ai_voice)
    when (val ai = look.ai) {
        is NarratorsLook.AiVoice.Ready -> RadioRow(
            title,
            look.chosen == ai.voice,
            { taps.choose(ai.voice) },
            text = stringResource(R.string.length_where, ai.name, stringResource(R.string.your_server))
        ) { LinkText(stringResource(R.string.change), taps::aiVoice) }
        is NarratorsLook.AiVoice.No -> RadioRow(
            title,
            false,
            {},
            whyNot = when (ai.why) {
                NarratorsLook.Why.NoVoice ->
                    stringResource(ai.why.text, Locale.forLanguageTag(look.language).displayLanguage)
                NarratorsLook.Why.Away if ai.saved > 0 ->
                    pluralStringResource(R.plurals.ai_saved, ai.saved, ai.saved)
                else -> stringResource(ai.why.text)
            }
        ) {
            if (ai.saved > 0) LinkText(stringResource(R.string.chapters), taps::aiVoice)
            if (ai.why == NarratorsLook.Why.NoServer || ai.why == NarratorsLook.Why.NoVoice) {
                LinkText(stringResource(R.string.how), { taps.how(ai.why) })
            }
        }
        NarratorsLook.AiVoice.Unknown ->
            RadioRow(title, false, {}, whyNot = stringResource(R.string.ai_asking))
    }
}

@Composable
private fun PhoneVoiceRow(look: NarratorsLook, taps: NarratorsTaps) = RadioRow(
    stringResource(R.string.phone_voice),
    look.chosen == Voice.Phone,
    { taps.choose(Voice.Phone) },
    text = stringResource(look.phoneVoice?.takeUnless { it.offline }?.let(::aboutVoice) ?: R.string.always_offline),
    whyNot = look.silent?.let { stringResource(it.text) }
)

@Composable
internal fun whereText(minutes: Int?, where: String) =
    if (minutes == null) where else stringResource(R.string.length_where, lengthText(minutes), where)

@Composable
internal fun NarrationBadge(score: NarrationScore?) {
    if (score == null) return
    ScoreBadge(
        score.stars,
        Modifier.padding(top = 4.dp),
        stringResource(R.string.narration_ratings, countText(score.ratings))
    )
}
