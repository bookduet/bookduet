package org.bookduet.screen.listen

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import org.bookduet.library.Country
import org.bookduet.library.ListenChoices
import org.bookduet.library.Narrated
import org.bookduet.library.Narrations
import org.bookduet.library.Settings
import org.bookduet.library.Shelf
import org.bookduet.library.ShelfBook
import org.bookduet.library.Voice
import org.bookduet.library.canBeSaid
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
    private val advice: Advice,
    private val country: Country
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    fun of(work: Long): Flow<NarratorsLook> = shelf.book(work).filterNotNull().flatMapLatest { book ->
        val name = with(book.work) { BookName(title, author, isbn, language) }
        combine(
            advice.score(name).map<_, ScoreDetails?> { it.what }.onStart { emit(null) },
            country.now.flatMapLatest { advice.offers(OffersAsked(name, it)) }.map<_, Offers?> { it.what }
                .onStart { emit(null) },
            narrations.of(work).catch { if (it !is SourceProblem) throw it }.onStart { emit(null) },
            settings.of(ListenChoices.voiceOf(work))
        ) { score, offers, narrated, last -> book.look(score?.narrations.orEmpty(), offers, narrated, last) }
    }

    suspend fun choose(work: Long, voice: Voice) = settings.set(ListenChoices.voiceOf(work), voice)

    private fun ShelfBook.look(
        told: List<ScoreDetails.Narration>,
        offers: Offers?,
        narrated: Narrated?,
        last: Voice?
    ): NarratorsLook {
        val own = copies.filter { it.isAudio }.sortedBy { it.saved == null }.map { it.asYours(told) }
        val names = own.map { it.narrator }
        val others = told.filter { it.narrator !in names }.mapNotNull { one ->
            val shop = one.shop ?: return@mapNotNull null
            val offer = offers?.audiobooks?.find { it.name.equals(shop, ignoreCase = true) } ?: return@mapNotNull null
            NarratorsLook.InShop(one.narrator, one.minutes, shop, offer.address, one.score())
        }
        val fromPhone = copies.any { it.canBeSaid }
        // What plays when the reader has chosen nothing yet.
        val usual = own.firstOrNull()?.voice ?: narrated?.let { Voice.Server(it.source, it.voice) }
            ?: Voice.Phone.takeIf { fromPhone }
        val still = last.takeIf { it !is Voice.Narrator || own.any { one -> one.voice == it } }
        return NarratorsLook(work.title, own, others, narrated != null, fromPhone, still ?: usual)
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
