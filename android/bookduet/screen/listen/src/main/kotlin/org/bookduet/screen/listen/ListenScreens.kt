package org.bookduet.screen.listen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import java.time.Clock
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.bookduet.library.DownloadChoices
import org.bookduet.library.FreeBook
import org.bookduet.library.ListenChoices
import org.bookduet.library.ListenChoices.Reader
import org.bookduet.library.Listening
import org.bookduet.library.Narrated
import org.bookduet.library.Narrations
import org.bookduet.library.Playing
import org.bookduet.library.ReadingVoice
import org.bookduet.library.Settings
import org.bookduet.library.Shelf
import org.bookduet.library.Sleep
import org.bookduet.library.Voice
import org.bookduet.library.Voices
import org.bookduet.library.VoicesFor
import org.bookduet.library.setSpeed
import org.bookduet.library.shortLanguage
import org.bookduet.library.speedOf
import org.bookduet.nav.BookRef
import org.bookduet.nav.Go
import org.bookduet.nav.LocalOutside
import org.bookduet.nav.Screens
import org.bookduet.nav.To
import org.bookduet.nav.listen
import org.bookduet.server.Offer
import org.bookduet.sources.SourceProblem
import org.bookduet.store.Books
import org.bookduet.store.Mark
import org.bookduet.store.MarkKind
import org.bookduet.store.Marks
import org.bookduet.ui.LocalMessages
import org.bookduet.ui.R as UiR

@ContributesIntoSet(AppScope::class)
@Inject
@Suppress("LongParameterList", "TooManyFunctions") // One for each screen.
class ListenScreens internal constructor(
    private val listening: Listening,
    private val voices: Voices,
    private val narrations: Narrations,
    private val narrators: Narrators,
    private val settings: Settings,
    private val shelf: Shelf,
    private val books: Books,
    private val marks: Marks,
    private val clock: Clock,
    /** For what goes on when the screen is left. */
    private val scope: CoroutineScope
) : Screens {

    override fun EntryProviderScope<To>.screens(go: Go) {
        entry<To.Player> { PlayerPlace(it, go) }
        entry<To.Speed> { SpeedOf(playing = true) }
        entry<To.UsualSpeed> { SpeedOf(playing = false) }
        entry<To.SleepTimer> { SleepTimer(go) }
        entry<To.UsualSleepTimer> { UsualSleepTimer() }
        entry<To.Listening> { ListeningSettings(go) }
        entry<To.Voices> { VoicesPlace(go) }
        entry<To.Narrators> { NarratorsPlace(it.work, go) }
        entry<To.AiVoice> { AiVoicePlace(it.work, go) }
        entry<To.MakeBook> { MakeBookPlace(it.work, go) }
    }

    @Composable
    private fun PlayerPlace(place: To.Player, go: Go) {
        val now by listening.now.collectAsStateWithLifecycle()
        val book by remember { shelf.book(place.work) }.collectAsStateWithLifecycle(null)
        val look by remember { playerLook() }.collectAsStateWithLifecycle(PlayerLook(15, 15, false, null))
        var started by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(place) {
            val asksForMore = place.copy != null || place.atMillis != null
            if (!started && (asksForMore || now?.work != place.work)) {
                listening.play(place.work, place.copy?.let(Voice::Narrator), place.atMillis)
            }
            started = true
        }
        LaunchedEffect(place.work) {
            // A book that was finished before is only looked at, or starts again.
            listening.now.map { it?.work == place.work && it.finished }.distinctUntilChanged().drop(1).first { it }
            go.instead(To.Finished(place.work))
        }
        val shown = now?.takeIf { it.work == place.work } ?: book?.let {
            with(it.work) { Playing(id, title, author, cover, true, null, 0, emptyList(), 0, null, 1f, null) }
        } ?: return
        PlayerScreen(
            shown,
            look.copy(hasText = book?.hasText == true, sleep = sleepText(shown.sleep, clock.millis())),
            playerTaps(place.work, shown, go)
        )
    }

    private fun playerLook(): Flow<PlayerLook> = combine(
        settings.of(ListenChoices.SkipBack),
        settings.of(ListenChoices.SkipForward)
    ) { back, forward -> PlayerLook(back, forward, false, null) }

    @Composable
    private fun playerTaps(work: Long, now: Playing, go: Go): PlayerTaps {
        val messages = LocalMessages.current
        val resources = LocalResources.current
        return object : PlayerTaps {
            override fun back() = go.back()
            override fun menu() = go.to(To.ReaderMenu(work))
            override fun speed() = go.to(To.Speed)
            override fun skip(seconds: Int) = listening.skip(seconds)
            override fun playOrPause() = when {
                !now.paused -> listening.pause()
                listening.now.value?.work == work -> listening.resume()
                else -> listening.play(work)
            }
            override fun sleepTimer() = go.to(To.SleepTimer)
            override fun seek(atMillis: Long) = listening.seek(atMillis)
            override fun chapters() = go.to(To.Contents(work))
            override fun text() = go.to(To.Read(work, listen = true))
            override fun chooseVoice() = go.to(To.Narrators(work))
            override fun bookmark() {
                val mark = now.bookmark()
                scope.launch { marks.put(mark) }
                val said = resources.getString(R.string.bookmarked, clockText(now.atMillis))
                messages.undoable(said, resources.getString(UiR.string.undo)) {
                    marks.put(mark.copy(deleted = true, changedAt = clock.millis()))
                }
            }
        }
    }

    private fun Playing.bookmark() = Mark(
        UUID.randomUUID().toString(),
        work,
        MarkKind.Bookmark,
        inAudio = true,
        at = "$atMillis",
        fraction = ofMillis?.let { atMillis.toDouble() / it } ?: 0.0,
        chapter = chapter,
        madeAt = clock.millis(),
        copy = (voice as? Voice.Narrator)?.copy
    )

    /** Of the book that is [playing], or of those without a speed of their own. */
    @Composable
    private fun SpeedOf(playing: Boolean) {
        val now by listening.now.collectAsStateWithLifecycle()
        val work = now?.work.takeIf { playing }
        val speed by remember(work) { settings.speedOf(work) }.collectAsStateWithLifecycle(null)
        val forAll by remember { settings.of(ListenChoices.OneSpeed) }.collectAsStateWithLifecycle(false)
        SpeedSheet(
            speed ?: return,
            { scope.launch { settings.setSpeed(work, it) } },
            forAll.takeIf { work != null },
            { all ->
                scope.launch {
                    if (all) settings.set(ListenChoices.Speed, speed ?: 1.0)
                    settings.set(ListenChoices.OneSpeed, all)
                }
            }
        )
    }

    @Composable
    private fun SleepTimer(go: Go) {
        val now by listening.now.collectAsStateWithLifecycle()
        val fade by remember { settings.of(ListenChoices.FadeOut) }.collectAsStateWithLifecycle(true)
        SleepSheet(
            now?.minutesLeft,
            now?.sleep != null,
            { minutes ->
                listening.sleep(
                    when (minutes) {
                        null -> null
                        ListenChoices.EndOfChapter -> Sleep.EndOfChapter
                        else -> Sleep.At(clock.millis() + minutes * MillisPerMinute)
                    }
                )
                go.back()
            },
            fade,
            { scope.launch { settings.set(ListenChoices.FadeOut, it) } }
        )
    }

    @Composable
    private fun UsualSleepTimer() {
        val chosen by remember { settings.of(ListenChoices.Sleep) }.collectAsStateWithLifecycle(null)
        val fade by remember { settings.of(ListenChoices.FadeOut) }.collectAsStateWithLifecycle(true)
        UsualSleepSheet(
            chosen ?: return,
            { scope.launch { settings.set(ListenChoices.Sleep, it) } },
            fade,
            { scope.launch { settings.set(ListenChoices.FadeOut, it) } }
        )
    }

    @Composable
    private fun ListeningSettings(go: Go) {
        val look by remember { listeningLook() }.collectAsStateWithLifecycle(null)
        val languages by remember { languages() }.collectAsStateWithLifecycle(emptyList())
        val first = languages.firstOrNull()
        val known by remember(first) { voices.of(first ?: DefaultLanguage) }.collectAsStateWithLifecycle(NoVoices)
        val hear = rememberHear()
        val taps = object : ListeningTaps {
            override fun back() = go.back()
            override fun speed() = go.to(To.UsualSpeed)
            override fun skipBack(seconds: Int) = keep { settings.set(ListenChoices.SkipBack, seconds) }
            override fun skipForward(seconds: Int) = keep { settings.set(ListenChoices.SkipForward, seconds) }
            override fun sleep() = go.to(To.UsualSleepTimer)
            override fun stepBack(on: Boolean) = keep { settings.set(ListenChoices.StepBack, on) }
            override fun reader(reader: Reader) = keep { voices.choose(reader) }
            override fun addServer() = go.to(To.AddSource)
            override fun hear(reader: Reader) {
                known.chosenIn(reader)?.let { hear(first ?: DefaultLanguage, it) }
            }
            override fun voices() = go.to(To.Voices)
        }
        val samples = Reader.entries.filter { known.chosenIn(it)?.hasSample == true }.toSet()
        look?.let { ListeningScreen(it.copy(languages = languages.map(::languageName), samples = samples), taps) }
    }

    private fun listeningLook(): Flow<ListeningLook> = combine(
        combine(settings.of(ListenChoices.Speed), settings.of(ListenChoices.Sleep), ::Pair),
        combine(settings.of(ListenChoices.SkipBack), settings.of(ListenChoices.SkipForward), ::Pair),
        settings.of(ListenChoices.StepBack),
        voices.fromServer,
        settings.of(ListenChoices.Aloud)
    ) { (speed, sleep), (back, forward), stepBack, server, reader ->
        ListeningLook(speed, back, forward, sleep, stepBack, server, reader)
    }

    /** The languages of the reader's books, or the phone's own while there are none. */
    private fun languages(): Flow<List<String>> = books.languages()
        .map { all -> all.map(::shortLanguage).distinct().ifEmpty { listOf(DefaultLanguage) } }.distinctUntilChanged()

    @Composable
    private fun VoicesPlace(go: Go) {
        val languages by remember { languages() }.collectAsStateWithLifecycle(emptyList())
        var open by rememberSaveable { mutableStateOf<String?>(null) }
        val language = open ?: languages.firstOrNull() ?: return
        val known by remember(language) { voices.of(language) }.collectAsStateWithLifecycle(NoVoices)
        val hear = rememberHear()
        val outside = LocalOutside.current
        val messages = LocalMessages.current
        val noSettings = stringResource(R.string.no_android_settings)
        val onlineOff = stringResource(R.string.online_voices_are_off)
        val privacy = stringResource(R.string.open_privacy)
        VoicesScreen(
            languages,
            language,
            { open = it },
            known,
            { voice ->
                if (voice is ReadingVoice.OnPhone && !voice.allowed) {
                    messages.offer(onlineOff, privacy) { go.to(To.Privacy) }
                } else {
                    keep { voices.choose(language, voice) }
                }
            },
            { hear(language, it) },
            { if (!outside.phoneSettings(SpeechSettings)) messages.say(noSettings) },
            go::back
        )
    }

    @Composable
    private fun rememberHear(): (String, ReadingVoice) -> Unit {
        val here = rememberCoroutineScope()
        val messages = LocalMessages.current
        val cantHear = stringResource(R.string.cant_hear)
        return { language, voice ->
            here.launch {
                try {
                    voices.hear(language, voice)
                } catch (_: SourceProblem) {
                    messages.say(cantHear)
                }
            }
        }
    }

    @Composable
    private fun NarratorsPlace(work: Long, go: Go) {
        val look by remember(work) { narrators.of(work) }.collectAsStateWithLifecycle(null)
        val outside = LocalOutside.current
        val messages = LocalMessages.current
        val resources = LocalResources.current
        val shown = look ?: return
        val taps = object : NarratorsTaps {
            private fun open(address: String) = outside.open(address).also {
                if (!it) messages.say(resources.getString(R.string.open_failed, address))
            }
            override fun choose(voice: Voice) = keep { narrators.choose(work, voice) }
            override fun aiVoice() = go.to(To.AiVoice(work))
            override fun how(why: NarratorsLook.Why) {
                if (why == NarratorsLook.Why.NoServer) go.to(To.WhatServerAdds) else open(HowToGiveVoices)
            }
            override fun get(reading: FreeBook) = keep { narrators.get(work, reading) }
            override fun shop(offer: Offer) {
                if (open(offer.address)) go.to(To.BackFromShop(BookRef.Yours(work), offer.name))
            }
            override fun country() = go.to(To.Country)
            override fun listen() {
                listening.play(work, shown.chosen)
                go.listen(work, shown.hasText)
            }
            override fun back() = go.back()
        }
        NarratorsScreen(shown, taps)
    }

    @Composable
    private fun AiVoicePlace(work: Long, go: Go) {
        val look by remember(work) { aiVoiceLook(work) }.collectAsStateWithLifecycle(null)
        val now by listening.now.collectAsStateWithLifecycle()
        val hear = rememberHear()
        val asking = rememberAsking()
        val shown = look ?: return
        val narrated = shown.narrated
        val voice = narrated?.let { Voice.Server(it.source, it.voice) }
        val playing = now?.takeIf { it.work == work && it.voice == voice && !it.paused }
            ?.let { narrated?.chapters?.getOrNull(it.chapterIndex)?.number }
        val taps = object : AiVoiceTaps {
            override fun back() = go.back()
            override fun voice(voice: ReadingVoice.OnServer) = keep { narrations.choose(work, voice) }
            override fun hear(voice: ReadingVoice.OnServer) = hear(shown.language, voice)
            override fun chapter(chapter: Narrated.Chapter) =
                if (chapter.number == playing) listening.pause() else listening.play(work, voice, chapter.atMillis)
            override fun save(chapters: List<Int>) = keep { narrations.save(work, chapters) }
            override fun stop(chapter: Int) = keep { narrations.stop(work, chapter) }
            override fun removeAll() = keep { narrations.remove(work) }
            override fun make() = go.to(To.MakeBook(work))
            override fun stopMaking() = asking { narrations.stopMaking(work) }
            override fun listen() {
                listening.play(work, voice)
                go.to(To.Read(work, listen = true))
            }
        }
        AiVoiceScreen(shown.copy(playing = playing), taps)
    }

    @Composable
    private fun MakeBookPlace(work: Long, go: Go) {
        val look by remember(work) { aiVoiceLook(work) }.collectAsStateWithLifecycle(null)
        val wifiOnly by remember { settings.of(DownloadChoices.wifiOnly) }.collectAsStateWithLifecycle(true)
        val asking = rememberAsking()
        val shown = look ?: return
        MakeBookSheet(shown.title, shown.narrated, wifiOnly) { atNight, bring ->
            asking { narrations.make(work, atNight, bring) }
            go.back()
        }
    }

    /** Asks the server something, and says so when it doesn't take it. */
    @Composable
    private fun rememberAsking(): (suspend () -> Unit) -> Unit {
        val messages = LocalMessages.current
        val noAnswer = stringResource(R.string.server_didnt_answer)
        val notTaken = stringResource(R.string.server_didnt_take)
        return { ask ->
            keep {
                try {
                    ask()
                } catch (_: SourceProblem.Unreachable) {
                    messages.say(noAnswer)
                } catch (_: SourceProblem) {
                    messages.say(notTaken)
                }
            }
        }
    }

    private fun aiVoiceLook(work: Long): Flow<AiVoiceLook> = combine(
        shelf.book(work).filterNotNull().map { it.work },
        narrations.of(work).map { AiVoiceLook("", it, if (it == null) AiVoiceLook.Problem.NoVoice else null) }
            .catch { if (it is SourceProblem) emit(AiVoiceLook("", null, AiVoiceLook.Problem.Away)) else throw it }
    ) { book, look -> look.copy(title = book.title, language = book.language ?: DefaultLanguage) }

    private fun keep(what: suspend () -> Unit) {
        scope.launch { what() }
    }

    private companion object {
        /** Android's screen for its voices, which has no name of its own in the SDK. */
        const val SpeechSettings = "com.android.settings.TTS_SETTINGS"
        const val MillisPerMinute = 60_000L
        const val HowToGiveVoices =
            "https://github.com/bookduet/bookduet/blob/main/docs/bookduet/GUIDE.md#give-the-server-voices"
        val NoVoices = VoicesFor(emptyList(), emptyList(), null, all = false)
        val DefaultLanguage: String get() = Locale.getDefault().language
    }
}
