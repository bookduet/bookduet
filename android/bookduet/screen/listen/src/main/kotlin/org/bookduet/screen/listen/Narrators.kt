package org.bookduet.screen.listen

import dev.zacsweers.metro.Inject
import java.util.Locale
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import org.bookduet.library.Aloud
import org.bookduet.library.Country
import org.bookduet.library.ListenChoices
import org.bookduet.library.Narrated
import org.bookduet.library.Narrations
import org.bookduet.library.ReadingVoice
import org.bookduet.library.Settings
import org.bookduet.library.Shelf
import org.bookduet.library.ShelfBook
import org.bookduet.library.Voice
import org.bookduet.library.Voices
import org.bookduet.library.VoicesFor
import org.bookduet.library.WhySilent
import org.bookduet.server.Advice
import org.bookduet.server.BookName
import org.bookduet.server.Offers
import org.bookduet.server.OffersAsked
import org.bookduet.server.ScoreDetails
import org.bookduet.sources.SourceProblem
import org.bookduet.store.Copy
import org.bookduet.store.isAudio

/** Puts together who can read a book: the reader's copies, what is known of other narrators, and the voices. */
@Inject
internal class Narrators(
    private val shelf: Shelf,
    private val narrations: Narrations,
    private val settings: Settings,
    private val voices: Voices,
    private val advice: Advice,
    private val country: Country,
    private val aloud: Aloud
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    fun of(work: Long): Flow<NarratorsLook> = shelf.book(work).filterNotNull().flatMapLatest { book ->
        val name = with(book.work) { BookName(title, author, isbn, language) }
        combine(
            advice.score(name).map<_, ScoreDetails?> { it.what }.onStart { emit(null) },
            country.now.flatMapLatest { advice.offers(OffersAsked(name, it)) }.map<_, Offers?> { it.what }
                .onStart { emit(null) },
            narrations.of(work).catch { if (it !is SourceProblem) throw it }.onStart { emit(null) },
            combine(
                settings.of(ListenChoices.voiceOf(work)),
                machines(book),
                // It may take a while to look into the file.
                aloud.silence(work).map { it to true }.onStart { emit(null to false) }
            ) { last, voices, (silent, isKnown) ->
                Machines(last, voices, silent ?: voices?.phoneSilence, isKnown)
            }
        ) { score, offers, narrated, machines ->
            book.look(score?.narrations.orEmpty(), offers, narrated, machines)
        }
    }

    /** Whom the reader chose [last], the voices of the language, and why the phone is [silent], once that [isKnown]. */
    private class Machines(val last: Voice?, val voices: VoicesFor?, val silent: WhySilent?, val isKnown: Boolean) {
        val phoneReads get() = isKnown && silent == null
    }

    /** The machines that can read [book]. Null as long as that isn't known. */
    private fun machines(book: ShelfBook): Flow<VoicesFor?> =
        voices.of(book.work.language ?: Locale.getDefault().language).map<_, VoicesFor?> { it }.onStart { emit(null) }

    /** The one that reads when the reader has chosen nobody. */
    private val VoicesFor.usual: Voice? get() = when (val voice = chosen) {
        is ReadingVoice.OnServer -> Voice.Server(voice.source, voice.voice)
        is ReadingVoice.OnPhone -> Voice.Phone
        null -> null
    }

    suspend fun choose(work: Long, voice: Voice) = settings.set(ListenChoices.voiceOf(work), voice)

    private fun ShelfBook.look(
        told: List<ScoreDetails.Narration>,
        offers: Offers?,
        narrated: Narrated?,
        machines: Machines
    ): NarratorsLook {
        val own = copies.filter { it.isAudio }.sortedBy { it.saved == null }.map { it.asYours(told) }
        val names = own.map { it.narrator }
        val others = told.filter { it.narrator !in names }.mapNotNull { one ->
            val shop = one.shop ?: return@mapNotNull null
            val offer = offers?.audiobooks?.find { it.name.equals(shop, ignoreCase = true) } ?: return@mapNotNull null
            NarratorsLook.InShop(one.narrator, one.minutes, shop, offer.address, one.score())
        }
        val usual = machines.voices?.usual?.takeIf {
            if (it is Voice.Server) narrated != null else machines.phoneReads
        }
        val still = machines.last.takeIf { it !is Voice.Narrator || own.any { one -> one.voice == it } }
        return NarratorsLook(
            work.title,
            own,
            others,
            narrated != null,
            machines.phoneReads,
            machines.silent,
            still ?: own.firstOrNull()?.voice ?: usual,
            machines.voices?.run {
                chosenIn(ListenChoices.Reader.Phone) as? ReadingVoice.OnPhone ?: onPhone.firstOrNull()
            }
        )
    }

    private fun Copy.asYours(told: List<ScoreDetails.Narration>) = NarratorsLook.Yours(
        Voice.Narrator(id),
        narrator,
        minutes,
        saved != null,
        told.find { it.narrator == narrator }?.score()
    )

    private fun ScoreDetails.Narration.score() = NarrationScore(score, ratings)
}
