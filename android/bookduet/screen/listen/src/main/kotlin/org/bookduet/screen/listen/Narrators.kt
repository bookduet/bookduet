package org.bookduet.screen.listen

import dev.zacsweers.metro.Inject
import java.time.Clock
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import org.bookduet.library.Aloud
import org.bookduet.library.Country
import org.bookduet.library.FreeBook
import org.bookduet.library.FreeBooks
import org.bookduet.library.Getting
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
import org.bookduet.library.editionsOf
import org.bookduet.server.Advice
import org.bookduet.server.BookName
import org.bookduet.server.Rights
import org.bookduet.server.ScoreDetails
import org.bookduet.server.bookName
import org.bookduet.shops.Shops
import org.bookduet.shops.ShopsWith
import org.bookduet.sources.SourceProblem
import org.bookduet.store.Copy
import org.bookduet.store.isAudio

/** Where the phone looks for a recording that the reader doesn't have. */
@Inject
internal class Recordings(
    private val advice: Advice,
    private val shops: Shops,
    private val free: FreeBooks,
    private val getting: Getting,
    private val country: Country,
    private val clock: Clock
) {
    class Found(
        val country: String,
        val told: List<ScoreDetails.Narration>,
        val shops: ShopsWith,
        val free: List<FreeBook>,
        /** The names of the free libraries, by their id. */
        val libraries: Map<String, String>
    )

    val today: LocalDate get() = LocalDate.now(clock)

    fun of(book: BookName): Flow<Found> = combine(
        country.now,
        advice.score(book).map { it.what.narrations }.onStart { emit(emptyList()) },
        shops.with(book).onStart { emit(ShopsWith()) },
        free.editionsOf(book.title, book.author, audio = true, language = book.language).map { it.readings }
            .onStart { emit(emptyList()) },
        free.libraries.map { all -> all.associate { it.id to it.name } },
        ::Found
    )

    suspend fun get(reading: FreeBook): Copy? = getting.get(reading)
}

/** Puts together who can read a book: the reader's copies, what others have of it, and the voices. */
@Inject
internal class Narrators(
    private val shelf: Shelf,
    private val narrations: Narrations,
    private val settings: Settings,
    private val voices: Voices,
    private val recordings: Recordings,
    private val aloud: Aloud
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    fun of(work: Long): Flow<NarratorsLook> = shelf.book(work).filterNotNull().map { it.work.bookName() }
        .distinctUntilChanged().flatMapLatest { name ->
            val language = name.language ?: Locale.getDefault().language
            combine(
                shelf.book(work).filterNotNull(),
                recordings.of(name),
                combine(
                    settings.of(ListenChoices.voiceOf(work)),
                    voices.of(language).map<_, VoicesFor?> { it }.onStart { emit(null) },
                    // It may take a while to look into the file.
                    aloud.silence(work).map { it to true }.onStart { emit(null to false) },
                    aiVoice(work, language),
                    ::Machines
                )
            ) { book, found, machines -> book.look(language, found, machines) }
        }

    /** Whom the reader chose [last], the [voices] of the language, and why the phone can't, once that is known. */
    private class Machines(
        val last: Voice?,
        val voices: VoicesFor?,
        silence: Pair<WhySilent?, Boolean>,
        val ai: NarratorsLook.AiVoice
    ) {
        val silent = silence.first ?: voices?.phoneSilence
        val phoneReads = silence.second && silent == null

        /** The one that reads when the reader has chosen nobody. */
        val usual: Voice? = when {
            voices?.chosen is ReadingVoice.OnServer && ai !is NarratorsLook.AiVoice.No ->
                (ai as? NarratorsLook.AiVoice.Ready)?.voice
            else -> Voice.Phone.takeIf { phoneReads }
        }

        /** Whether [last] can still read it, as far as is known. */
        fun lasts(own: List<Voice>): Boolean = when (last) {
            null -> false
            is Voice.Narrator -> last in own
            is Voice.Server ->
                ai == NarratorsLook.AiVoice.Unknown || (ai as? NarratorsLook.AiVoice.Ready)?.voice == last
            Voice.Phone -> phoneReads
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun aiVoice(work: Long, language: String): Flow<NarratorsLook.AiVoice> =
        voices.fromServer.flatMapLatest { isServer ->
            if (!isServer) return@flatMapLatest flowOf(NarratorsLook.AiVoice.No(NarratorsLook.Why.NoServer))
            combine(
                voices.of(language),
                settings.of(ListenChoices.voiceOf(work)),
                aloud.silence(work).onStart { emit(null) },
                ::Triple
            ).flatMapLatest { (known, last, silence) ->
                // Why the book is silent is said of all voices at once.
                if (silence == null) aiVoice(work, known, last) else flowOf(NarratorsLook.AiVoice.Unknown)
            }.onStart { emit(NarratorsLook.AiVoice.Unknown) }
        }.distinctUntilChanged()

    private fun aiVoice(work: Long, known: VoicesFor, last: Voice?): Flow<NarratorsLook.AiVoice> {
        val own = known.onServerAfter(last)
        val away = NarratorsLook.AiVoice.No(NarratorsLook.Why.Away)
        return when {
            own != null && own.source in known.away ->
                narrations.of(work).map { it?.whatIsSaved() ?: away }
                    .catch { if (it is SourceProblem) emit(away) else throw it }
            !known.all -> flowOf(NarratorsLook.AiVoice.Unknown)
            own != null -> flowOf(NarratorsLook.AiVoice.Ready(own.asVoice(), own.name))
            known.away.isNotEmpty() -> flowOf(away)
            else -> flowOf(NarratorsLook.AiVoice.No(NarratorsLook.Why.NoVoice))
        }
    }

    /** What can be heard while the server is away. */
    private fun Narrated.whatIsSaved(): NarratorsLook.AiVoice {
        val name = voices.find { it.source == source && it.voice == voice }?.name ?: voice
        return if (allSaved) NarratorsLook.AiVoice.Ready(Voice.Server(source, voice), name)
        else NarratorsLook.AiVoice.No(
            NarratorsLook.Why.Away,
            saved = chapters.count { it.state == Narrated.State.Saved }
        )
    }

    suspend fun choose(work: Long, voice: Voice) = settings.set(ListenChoices.voiceOf(work), voice)

    /** The reading is the reader's from now on, and reads the book. */
    suspend fun get(work: Long, reading: FreeBook) {
        recordings.get(reading)?.let { choose(work, Voice.Narrator(it.id)) }
    }

    private fun ShelfBook.look(language: String, found: Recordings.Found, machines: Machines): NarratorsLook {
        val own = copies.filter { it.isAudio }.sortedBy { it.saved == null }.map { it.asYours(found) }
        val names = own.map { it.narrator }
        val inShops = found.told.filter { it.narrator !in names }.mapNotNull { one ->
            found.shops.audiobooks.find { it.name.equals(one.shop, ignoreCase = true) }
                ?.let { NarratorsLook.InShop(one.narrator, one.minutes, it, one.score()) }
        }
        return NarratorsLook(
            work.title,
            language,
            found.country,
            hasText,
            own,
            found.free.filter { one -> copies.none { it.source == one.library.id && it.key == one.found.key } },
            inShops,
            // What one keeps comes first, and then those that say what it costs, so surely have it.
            (found.shops.audiobooks - inShops.map { it.offer }.toSet())
                .sortedWith(compareBy({ it.rights != Rights.Kept }, { it.price == null })),
            found.shops.asOf?.takeIf { found.shops.audiobooks.any { it.price != null } },
            recordings.today,
            machines.ai,
            machines.phoneReads,
            machines.silent,
            machines.last.takeIf { machines.lasts(own.map { it.voice }) } ?: own.firstOrNull()?.voice ?: machines.usual,
            machines.voices?.run {
                chosenIn(ListenChoices.Reader.Phone) as? ReadingVoice.OnPhone ?: onPhone.firstOrNull()
            }
        )
    }

    private fun Copy.asYours(found: Recordings.Found) = NarratorsLook.Yours(
        Voice.Narrator(id),
        narrator,
        minutes,
        when {
            saved != null -> NarratorsLook.Place.Phone
            else -> found.libraries[source]?.let(NarratorsLook.Place::Free) ?: NarratorsLook.Place.Server
        },
        found.told.find { it.narrator == narrator }?.score()
    )

    private fun ScoreDetails.Narration.score() = NarrationScore(score, ratings)
}
