package org.bookduet.player

import android.content.Context
import android.os.SystemClock
import androidx.media3.common.PlaybackException
import app.tfdn.lirelle.core.audio.timer.ResumeRewind
import app.tfdn.lirelle.core.audio.timer.SleepChoice
import app.tfdn.lirelle.core.audio.timer.SleepTimer
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.io.IOException
import java.time.Clock
import kotlin.math.abs
import kotlin.math.ceil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import org.bookduet.library.Here
import org.bookduet.library.ListenChoices
import org.bookduet.library.Listening
import org.bookduet.library.Opinions
import org.bookduet.library.Playing
import org.bookduet.library.Progress
import org.bookduet.library.Settings
import org.bookduet.library.Shelf
import org.bookduet.library.ShelfBook
import org.bookduet.library.Sleep
import org.bookduet.library.Voice
import org.bookduet.library.setSpeed
import org.bookduet.library.speedOf
import org.bookduet.player.text.NoWords
import org.bookduet.sources.SourceProblem
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.bookduet.store.Places

/** What a listener likes, as the player needs it at once. */
internal data class Likes(
    val stepBack: Boolean = true,
    val fade: Boolean = true,
    val back: Int = 15,
    val forward: Int = 15,
    val sleep: Int = ListenChoices.EndOfChapter
)

/**
 * The one player of the app: opens a book with a voice, keeps the place, and says what is heard. The service in the
 * background only shows it to the phone. Everything in it happens on the main thread.
 */
@ContributesBinding(AppScope::class)
@SingleIn(AppScope::class)
@Inject
@Suppress("TooManyFunctions", "LongParameterList") // One for each button.
class Player internal constructor(
    private val context: Context,
    http: OkHttpClient,
    private val shelf: Shelf,
    private val places: Places,
    private val readers: Readers,
    private val reels: Reels,
    private val settings: Settings,
    private val progress: Progress,
    private val opinions: Opinions,
    private val lastBook: LastBook,
    private val online: Online,
    private val clock: Clock,
    /** For what must be written down even when nobody listens any more. */
    private val scope: CoroutineScope
) : Listening {
    private val main = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val state = MutableStateFlow<Playing?>(null)
    override val now: StateFlow<Playing?> = state

    internal val likes: StateFlow<Likes> = combine(
        settings.of(ListenChoices.StepBack),
        settings.of(ListenChoices.FadeOut),
        settings.of(ListenChoices.SkipBack),
        settings.of(ListenChoices.SkipForward),
        settings.of(ListenChoices.Sleep),
        ::Likes
    ).stateIn(scope, SharingStarted.Eagerly, Likes())

    /** Made when something is first played. */
    internal val deck: Deck by lazy { Deck(context, http, Heard()) }
    private val background = Background(context)

    private var book: ShelfBook? = null
    private var voice: Voice? = null
    private var reel: Reel? = null

    private var opening: Job? = null
    private var following: Job? = null
    private var ticking: Job? = null
    private var waiting: Job? = null

    private val snooze = SleepTimer { SystemClock.elapsedRealtime() }
    private val retries = Retries()
    private var askedAgain = false
    private var problem: String? = null
    private var finished = false

    /** Whether the reader wants to hear it, also while it is being opened. */
    private var wanted = false

    /** Whether [voice] reads only until the one it should be can be reached. */
    private var isForNow = false
    private var pausedAt: Long? = null
    private var savedAt = 0L

    /** Writes the place down, last of all that of the page. */
    internal var saving: Job? = null
        private set

    /** Whether the voice was heard or moved since its place was written down. */
    private var moved = false

    /** Where the reader was last by eye. */
    internal var readTo: Place? = null
        private set

    /** Where to start. */
    private sealed interface From {
        data object LastPlace : From

        data class Time(val millis: Long) : From

        data class Text(val place: String, val fraction: Double, val copy: Long?) : From
    }

    override fun play(work: Long, voice: Voice?, atMillis: Long?) =
        open(work, voice, atMillis?.let(From::Time) ?: From.LastPlace)

    override fun playFrom(work: Long, place: String, fraction: Double, copy: Long?) =
        open(work, null, From.Text(place, fraction, copy))

    private fun open(work: Long, asked: Voice?, from: From, play: Boolean = true) {
        val copy = if (from is From.Text) from.copy else readTo?.copy
        val reel = reel?.takeIf { book?.work?.id == work && it.isOf(copy) }
        if (reel != null && (asked == null || asked == voice)) {
            if (from != From.LastPlace) {
                seek(reel.timeOf(from))
                // It is said in this copy, wherever the page was before.
                wanted = true
            }
            return resume()
        }
        if (state.value?.work != work) snooze.cancel()
        // The voice that reads now hands over where it is.
        leave()
        wanted = play
        opening = main.launch {
            try {
                load(shelf.book(work).first() ?: return@launch clear(), asked, from)
            } catch (trouble: SourceProblem) {
                fail(troubleOf(trouble))
            } catch (trouble: IOException) {
                fail(troubleOf(trouble))
            } catch (trouble: NoWords) {
                fail(troubleOf(trouble))
            } catch (trouble: NoVoice) {
                fail(troubleOf(trouble))
            }
        }
    }

    /** Whether it says the text of [copy], or what isn't known to be another. */
    private fun Reel.isOf(copy: Long?) = copy == null || textOf == null || textOf == copy

    private suspend fun load(book: ShelfBook, asked: Voice?, from: From) {
        // Another voice of the same book goes on where the one before it stopped.
        saving?.join()
        this.book = book
        publish()
        background.start()
        val choice = readers.of(book, asked)
        val voice = choice.voice
        this.voice = voice
        isForNow = choice.isForNow
        if (!isForNow) settings.set(ListenChoices.voiceOf(book.work.id), voice)
        val chosen = settings.of(ListenChoices.voiceOf(book.work.id)).first()
        lastBook.work = book.work.id
        val read = (from as? From.Text)?.copy ?: places.of(book.work.id).first().find(::isMyReading)?.copy
        val reel = reels.open(book, voice, read)
        val at = if (from == From.LastPlace) reel.lastPlace(book.work.id) else reel.timeOf(from)
        this.reel = reel
        deck.load(reel, at)
        snooze.moved(reel.line.chapterEnd(at))
        moved = from != From.LastPlace
        follow(book.work.id, reel, chosen)
        if (wanted) return resume()
        // Paused before it could be heard: the reader still said where to go on.
        save(over = true)
        publish()
    }

    /** [chosen] is whom the reader had chosen, which may be somebody else than reads for now. */
    private fun follow(work: Long, reel: Reel, chosen: Voice?) {
        following = main.launch {
            launch {
                settings.speedOf(work).collect {
                    deck.player.setPlaybackSpeed(it.toFloat())
                    publish()
                }
            }
            launch { reel.made.collect { publish() } }
            launch { reel.changes.collect { deck.renew() } }
            launch {
                places.of(work).collect { all ->
                    readTo = all.find(::isMyReading)
                }
            }
            // The reader chooses who reads in a list, not here.
            launch {
                val other = settings.of(ListenChoices.voiceOf(work)).first { it != null && it != voice && it != chosen }
                open(work, other, From.LastPlace, play = wanted)
            }
        }
    }

    private fun Reel.timeOf(from: From): Long = when (from) {
        From.LastPlace -> deck.at
        is From.Time -> from.millis
        is From.Text -> timeOf(from.place, from.fraction, from.copy)
    }

    /**
     * The page and the voice count a book differently, but not by much where there are words on all pages. Unless the
     * [copy] is known, a place far off is one in another.
     */
    private fun Reel.timeOf(place: String, fraction: Double, copy: Long?, chapter: String? = null): Long {
        val told = pieceAt(place)?.let(line::startOf)
        val isIt = copy != null && copy == textOf
        return told?.takeIf { isIt || abs(line.fractionAt(it) - fraction) < AnotherCopy }
            ?: line.atFraction(fraction, chapter)
    }

    private fun Reel.timeRead(place: Place) = timeOf(place.at, place.fraction, place.copy, place.chapter)

    private fun isMyReading(place: Place) = place.device == Place.ThisDevice && place.kind == PlaceKind.Text

    /** The time holds only for the recording it was measured in, and as long as that is known to last as long. */
    private fun Reel.timeOf(heard: Place): Long {
        val same = heard.copy == null || heard.copy == (this@Player.voice as? Voice.Narrator)?.copy
        val at = heard.at.toLongOrNull()?.takeIf {
            same && abs(
                line.fractionAt(it) - heard.fraction
            ) < Progress.SamePage
        }
        return at ?: line.atFraction(heard.fraction)
    }

    /** Where the reader was, by ear or by eye, whichever was later. */
    private suspend fun Reel.lastPlace(work: Long): Long {
        val mine = places.of(work).first().filter { it.device == Place.ThisDevice }
        val heard = mine.find { it.kind == PlaceKind.Audio }
        val read = mine.find { it.kind == PlaceKind.Text }
        pausedAt = mine.maxOfOrNull { it.seenAt }
        val at = when {
            read != null && (heard == null || read.isReadOn(heard.fraction, heard.seenAt)) ->
                timeRead(read)
            heard == null -> line.atFraction(shelf.book(work).first()?.reading?.fraction ?: 0.0)
            else -> timeOf(heard)
        }
        return startIfOver(at)
    }

    /** Whether the reader went on by eye after a voice had stopped at [heard]. A page starts a little before that. */
    private fun Place.isReadOn(heard: Double, since: Long) =
        seenAt - since > Progress.Behind && fraction - heard !in -OnePage..Progress.SamePage

    /** A book that is over starts again. */
    private fun Reel.startIfOver(at: Long) = at.takeIf { it < line.total - AlmostOver } ?: 0

    override fun resume() {
        val reel = reel?.takeIf { wanted || it.isOf(readTo?.copy) }
        if (reel == null) {
            val work = book?.work?.id ?: return
            if (opening?.isActive == true) {
                wanted = true
            } else {
                open(work, voice.takeUnless { isForNow }, From.LastPlace)
            }
            return publish()
        }
        val readOn = readTo?.takeIf { !wanted && it.isReadOn(reel.line.fractionAt(deck.at), savedAt) }
        wanted = true
        when {
            readOn != null -> deck.seek(reel.startIfOver(reel.timeRead(readOn)))
            finished -> deck.seek(0)
            else -> stepBack()
        }
        finished = false
        pausedAt = null
        problem = null
        waiting?.cancel()
        background.start()
        if (deck.player.playerError != null) deck.again()
        deck.player.play()
        publish()
    }

    private fun stepBack() {
        val pause = clock.millis() - (pausedAt ?: return)
        if (pause < ShortPause) return
        val at = ResumeRewind.resumeAt(deck.at, pause, likes.value.stepBack)
        if (at != deck.at) deck.seek(at)
    }

    override fun pause() {
        if (book == null) return
        wanted = false
        waiting?.cancel()
        if (reel != null) deck.player.pause()
        paused()
    }

    private fun paused() {
        wanted = false
        pausedAt = clock.millis()
        deck.player.volume = 1f
        save(over = true)
        publish()
    }

    override fun skip(seconds: Int) = seek(deck.at + seconds * MillisPerSecond)

    override fun seek(atMillis: Long) {
        val line = reel?.line ?: return
        val at = atMillis.coerceIn(0, line.total)
        finished = false
        deck.seek(at)
        moved = true
        // Not a pause any more: the reader has said where to go on.
        pausedAt = null
        snooze.moved(line.chapterEnd(at))
        save(over = !wanted)
        publish()
    }

    override fun speed(speed: Float) {
        val work = book?.work?.id ?: return
        // Written as a person would: 1.2, not 1.2000000476837158.
        scope.launch { settings.setSpeed(work, speed.toString().toDouble()) }
    }

    override fun sleep(sleep: Sleep?) {
        // It can be turned off also while the book isn't open.
        if (sleep == null) snooze.cancel()
        val line = reel?.line ?: return publish()
        deck.player.volume = 1f
        val choice = when (sleep) {
            null -> return publish()
            Sleep.EndOfChapter -> SleepChoice.EndOfChapter
            is Sleep.At -> SleepChoice.Minutes(
                ceil((sleep.until - clock.millis()) / MillisPerMinute).toInt().coerceAtLeast(1)
            )
        }
        snooze.start(choice, deck.at, line.chapterEnd(deck.at), likes.value.fade)
        publish()
    }

    /** Starts the timer the reader likes, or stops the one that runs: one button, for the phone's own controls. */
    internal fun sleepOrNot() {
        val minutes = likes.value.sleep
        when {
            snooze.state.value != null -> sleep(null)
            minutes == ListenChoices.EndOfChapter -> sleep(Sleep.EndOfChapter)
            else -> sleep(Sleep.At(clock.millis() + (minutes * MillisPerMinute).toLong()))
        }
    }

    override fun stop() {
        leave()
        clear()
    }

    /** The app was swiped away, or Android ends it. */
    internal fun saveNow() = save()

    private fun leave() {
        opening?.cancel()
        following?.cancel()
        ticking?.cancel()
        waiting?.cancel()
        if (reel != null) {
            save(over = true)
            deck.clear()
        }
        reel = null
        book = null
        voice = null
        problem = null
        finished = false
        askedAgain = false
        pausedAt = null
        moved = false
        readTo = null
        retries.reset()
    }

    private fun clear() {
        wanted = false
        snooze.cancel()
        state.value = null
        background.stop()
    }

    private fun fail(trouble: Trouble) {
        problem = context.say(trouble)
        if (reel != null) deck.player.pause()
        paused()
    }

    /** Nothing came in time, or it can't be played. What may pass is waited for. */
    private fun broke(error: PlaybackException) {
        val trouble = troubleOf(error)
        val wait = if (trouble == Trouble.Connection && wanted) retries.next() else null
        when {
            wait != null -> {
                problem = context.getString(R.string.waiting_for_connection)
                waiting = main.launch {
                    online.waitForChange(wait)
                    deck.again()
                }
                publish()
            }
            // A way to a file may hold only for a while: a new one is asked for, once.
            trouble == Trouble.Login && !askedAgain -> openAgain()
            else -> fail(trouble)
        }
    }

    private fun openAgain() {
        val book = book ?: return
        val voice = voice ?: return
        val at = deck.at
        askedAgain = true
        opening = main.launch {
            try {
                val reel = reels.open(book, voice, reel?.textOf)
                this@Player.reel = reel
                deck.load(reel, at)
            } catch (trouble: SourceProblem) {
                fail(troubleOf(trouble))
            }
        }
    }

    private fun tick() {
        val line = reel?.line ?: return
        val at = deck.at
        val asked = snooze.onTick(at, line.chapterEnd(at))
        deck.player.volume = asked.volume
        if (asked.pauseNow) {
            deck.player.pause()
            snooze.consumeResumePoint()?.takeIf { likes.value.fade }?.let(deck::seek)
            paused()
            // It has gone back already.
            pausedAt = null
        } else if (clock.millis() - savedAt >= SaveEvery) {
            save()
        }
        publish()
    }

    private fun Line.chapterEnd(at: Long) = endOf(chapterAt(at))

    /** Writes the place down. [over] when the voice stops here. */
    private fun save(over: Boolean = false) {
        val work = book?.work?.id ?: return
        val reel = reel ?: return
        // The reader may have gone on by eye since.
        if (!moved) return
        moved = deck.player.isPlaying
        val at = deck.at
        val fraction = reel.line.fractionAt(at)
        val chapter = titleOf(reel.line, reel.line.chapterAt(at))
        // The time of a machine's voice means nothing to another player.
        val copy = (voice as? Voice.Narrator)?.copy
        val here = Here(work, PlaceKind.Audio, fraction, "$at", chapter = chapter, copy = copy)
        val text = reel.sentence(deck.piece)?.at
        savedAt = clock.millis()
        saving = scope.launch { progress.heard(here, text, reel.textOf, over) }
    }

    private fun titleOf(line: Line, chapter: Int) =
        line.chapters[chapter].title ?: context.getString(R.string.chapter_number, chapter + 1)

    private fun publish() {
        val book = book ?: return
        val line = reel?.line
        val at = if (line == null) 0 else deck.at
        val chapter = line?.chapterAt(at) ?: 0
        state.value = Playing(
            book.work.id,
            book.work.title,
            book.work.author,
            book.work.cover,
            !wanted,
            line?.let { titleOf(it, chapter) },
            chapter,
            line?.let(::chaptersOf).orEmpty(),
            at,
            line?.total,
            if (line == null) 1f else deck.player.playbackParameters.speed,
            snooze.state.value?.let { timer ->
                timer.remainingMs?.let { Sleep.At(clock.millis() + it) }
                    ?: Sleep.EndOfChapter
            },
            reel?.sentence(deck.piece)?.let { it.range ?: it.at },
            problem ?: making(),
            voice,
            finished,
            reel?.textOf
        )
    }

    /** The same list as long as it is the same book: a book may have hundreds, and this is said twice a second. */
    private fun chaptersOf(line: Line): List<Playing.Chapter> {
        val before = state.value?.takeIf { it.work == book?.work?.id && it.ofMillis == line.total }?.chapters
        return before?.takeIf { it.size == line.chapters.size }
            ?: line.chapters.mapIndexed { index, one -> Playing.Chapter(titleOf(line, index), one.at) }
    }

    private fun making(): String? = reel?.made?.value?.takeIf { !deck.player.isPlaying && wanted }
        ?.let { context.getString(R.string.chapter_being_made, (it * Percent).toInt()) }

    private inner class Heard : Deck.Listener {
        override fun changed() {
            val playing = deck.player.isPlaying
            if (playing) {
                moved = true
                problem = null
                askedAgain = false
                retries.reset()
            }
            if (playing && ticking?.isActive != true) {
                ticking = main.launch {
                    while (deck.player.isPlaying) {
                        tick()
                        delay(untilNextTick())
                    }
                }
            }
            publish()
        }

        override fun stoppedByPhone() = paused()

        override fun ended() {
            val work = book?.work?.id ?: return
            finished = true
            deck.player.pause()
            snooze.cancel()
            paused()
            val placeSaved = saving
            scope.launch {
                placeSaved?.join()
                opinions.finish(listOf(work))
            }
        }

        override fun broke(problem: PlaybackException) = this@Player.broke(problem)
    }

    /** Twice a second, or just when the timer runs out. */
    private fun untilNextTick(): Long {
        val left = snooze.msUntilPause(deck.at) ?: return Tick
        val speed = if (snooze.state.value?.choice == SleepChoice.EndOfChapter) {
            deck.player.playbackParameters.speed
        } else {
            1f
        }
        return (left / speed).toLong().coerceIn(ShortTick, Tick)
    }

    private companion object {
        const val Tick = 500L
        const val ShortTick = 20L
        const val SaveEvery = 5_000L

        /** After a pause as short as this one still knows what was said. */
        const val ShortPause = 60_000L
        const val AlmostOver = 2_000L
        const val AnotherCopy = 0.1

        /** As much of a book as a page may hold: of a short one. */
        const val OnePage = 0.01
        const val MillisPerSecond = 1_000L
        const val MillisPerMinute = 60_000.0
        const val Percent = 100
    }
}
