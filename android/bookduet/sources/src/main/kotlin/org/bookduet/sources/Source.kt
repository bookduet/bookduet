package org.bookduet.sources

import java.security.cert.X509Certificate
import kotlinx.coroutines.flow.Flow
import okhttp3.Headers
import okhttp3.HttpUrl
import org.bookduet.store.Copy
import org.bookduet.store.FoundBook
import org.bookduet.store.Mark
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.bookduet.store.Refused
import org.bookduet.store.Sitting

/**
 * A place that has books: a folder, a server, a free library. What it can't do stays null, and the app hides what
 * needs it. Everything here may throw [SourceProblem], and nothing else.
 */
interface Source {

    /** Everything it has, in pieces, so that a large library shows its first books at once. */
    fun books(): Flow<List<FoundBook>>

    /** Where the bytes of [copy] are. */
    suspend fun open(copy: Copy): Opened

    /**
     * Where the picture at [address] is, with what lets one in, for an address this source wrote in
     * [FoundBook.cover]. Null when it isn't this source's, or when it needs no login.
     */
    suspend fun cover(address: String): Opened? = null

    /** The files [books] came across that can't be opened. */
    suspend fun refused(): List<Refused> = emptyList()

    /** What it wants to see with each request. The shared HTTP client adds it to everything under its address. */
    val login: Login? get() = null

    /** Null for one that can only be asked for everything. */
    val changes: Changes? get() = null
    val libraries: Libraries? get() = null
    val sync: Sync? get() = null
    val narration: Narration? get() = null
    val catalogue: Catalogue? get() = null
    val folders: Folders? get() = null
}

sealed interface Opened {
    /** On the phone: a file path or a `content:` address. */
    data class Here(val address: String) : Opened

    /**
     * On a server: ask it with the shared HTTP client, which adds the login. [headers] are what else it needs. They are
     * secret: never log them.
     */
    data class There(val address: HttpUrl, val headers: Headers = Headers.EMPTY) : Opened

    /** An audiobook in several files, in order. */
    data class Parts(val parts: List<Part>) : Opened

    data class Part(val from: Opened, val title: String?, val millis: Long?)
}

/** A server that can tell what changed, so that a check needn't read a whole library again. */
interface Changes {
    /** A text that stays the same as long as nothing changes. */
    suspend fun state(): String

    /** What changed since [state] was [before]. Null when that can't be told: then everything is read. */
    suspend fun since(before: String): Changed? = null

    /** The [books] that are new or changed, and the [keys] of all there are: whole only once [books] were read. */
    class Changed(val books: Flow<List<FoundBook>>, val keys: Collection<String>)
}

/** A server that divides its books, so that some of them can stay out. */
interface Libraries {
    data class Library(val id: String, val name: String, val books: Int, val shown: Boolean)

    suspend fun all(): List<Library>

    suspend fun show(ids: Set<String>)
}

/** A server that keeps places, notes and reading time. What it doesn't keep it ignores. */
interface Sync {
    /** Whether it keeps reading time. */
    val time: Boolean get() = false

    /** Whether it keeps the place of each device. One that doesn't has only the last, whoever sent it. */
    val eachDevice: Boolean get() = false

    /** Whether it moves the place in the text along with the one in the recording, and back, to the exact word. */
    suspend fun together(key: String): Boolean = false

    /** The places of every device in the book the source calls [key], the reader's other apps included. */
    suspend fun places(key: String): List<RemotePlace>

    suspend fun send(key: String, place: Place)

    /** All that this device has: its place in the text, in the recording, or both. */
    suspend fun send(key: String, places: List<Place>) = places.forEach { send(key, it) }

    /** Whether the reader has finished the book. Null when they haven't, or when the server says nothing about it. */
    suspend fun finished(key: String): Finish? = null

    /**
     * Also that they have opened it again. A server may have forgotten by then how far it was read: [place] is where
     * the reader goes on, unless that is the beginning.
     */
    suspend fun send(key: String, finish: Finish, place: Place?) = Unit

    /** Whether [marks] has those that were taken away too, as deleted. Else one that is no longer there is gone. */
    val namesGone: Boolean get() = false

    suspend fun marks(key: String): List<RemoteMark> = emptyList()

    suspend fun send(key: String, mark: Mark) = Unit

    suspend fun send(key: String, sitting: Sitting) = Unit
}

/** A [Place] before the phone knows which work it is in. */
data class RemotePlace(
    val device: String,
    val name: String?,
    val kind: PlaceKind,
    val fraction: Double,
    val at: String?,
    val page: Int?,
    val seenAt: Long,
    val chapter: String? = null
)

/** Whether a book is finished: when it was, and null when the reader has opened it again since. */
data class Finish(val at: Long?, val saidAt: Long)

data class RemoteMark(val id: String, val mark: Mark, val changedAt: Long)

/** A server that can read aloud. The app gives it the text, so that every book can be read, wherever it is from. */
interface Narration {
    /** [sample] lets one hear it before choosing. */
    data class Voice(
        val id: String,
        val name: String,
        val language: String,
        val about: String?,
        val sample: Opened.There? = null
    )

    /**
     * A sentence and where it stands, by which a voice pauses and raises its tone: in its [paragraph] it is the one [at]
     * this place, and [next] is the first one after that.
     */
    data class Placed(
        val text: String,
        val paragraph: List<String> = listOf(text),
        val at: Int = 0,
        val next: String? = null
    )

    suspend fun voices(language: String): List<Voice>

    /** The sound of [sentence] in [book] as a sound file. The app has its own name for each book. */
    suspend fun say(sentence: Placed, voice: String, book: String): ByteArray

    /** How [voice] reads whole books ahead. Null when it says only what it is asked for. */
    fun ahead(voice: String): Ahead? = null

    /** How [voice] learns to say a word otherwise. Null when it can't, or when its server is too old for that. */
    suspend fun corrections(voice: String): Corrections? = null
}

/**
 * Words that a server says as the reader wants them, in one book or in all. An acute accent after a vowel is the
 * stress.
 */
interface Corrections {
    /** How a word is said [now], and the [others] to choose from. */
    data class Readings(val now: String, val others: List<String>)

    /** [name] is the app's own. The [title] is for a list of what was corrected. */
    data class Book(val name: String, val title: String)

    suspend fun readings(word: String, book: String): Readings

    /** The sound of [text] with [word] as it is [said], just this once. */
    suspend fun hear(text: String, word: String, said: String, book: String): ByteArray

    /** Without a [book] it is for all of them. */
    suspend fun correct(word: String, said: String, book: Book?)
}

/**
 * Has a server read a whole book, so that nobody waits for a sentence later. The app names the book by a [key][make]
 * of its own. A server that is too old for it has nothing at all: [SourceProblem.NotFound].
 */
interface Ahead {
    /** [name] is the app's own, for the words that are corrected in it. */
    class Book(val name: String, val title: String, val author: String, val chapters: List<Chapter>)

    /** In each of its [paragraphs] are so many of the [sentences]. */
    class Chapter(val title: String?, val sentences: List<String>, val paragraphs: List<Int>)

    /** [made] says of each chapter how much of it is there, from 0 to 1. */
    data class Progress(val state: State, val made: List<Double>, val atNight: Boolean = false)

    enum class State { Waiting, Making, Stopped, Ready }

    /** Null when nobody asked for it. */
    suspend fun of(key: String): Progress?

    /** Begins, or goes on with one that was stopped. */
    suspend fun make(key: String, book: Book, atNight: Boolean)

    suspend fun stop(key: String)
}

/** A source too large to list, such as a free library: it is searched, and a book is added when it is wanted. */
interface Catalogue {
    /** [text] empty asks for what is worth showing first. */
    suspend fun find(text: String, language: String? = null, audio: Boolean? = null, limit: Int = 30): List<FoundBook>

    /** The books of [genre], the best known first. None where a library can't be asked for one. */
    suspend fun ofGenre(genre: Genre, language: String?, audio: Boolean?, limit: Int): List<FoundBook> = emptyList()

    /** [book] with what [find] left out because it takes a question of its own, such as what it is about. */
    suspend fun details(book: FoundBook): FoundBook = book
}

/** Why a source couldn't do it, in the ways the reader can do something about. */
sealed class SourceProblem(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class Unreachable(val host: String, val port: Int?, cause: Throwable? = null) : SourceProblem("no answer", cause)

    /** It is there, but it isn't sure that it is the right one: its certificate is of the reader's own making. */
    class Untrusted(val host: String, val certificate: X509Certificate) : SourceProblem("certificate not trusted")

    /** It answers only without encryption, and isn't on a home network: a password would be open to others. */
    class NotEncrypted(val address: HttpUrl) : SourceProblem("not encrypted")

    class NotAnAddress : SourceProblem("not an address")

    class WrongLogin : SourceProblem("wrong login")

    /** The server has no page to sign in on in the browser. */
    class NoPage : SourceProblem("no page to sign in on")

    /** There is a server, but of another kind; [kind] when it can be told which. */
    class OtherServer(val kind: String?, cause: Throwable? = null) : SourceProblem("another kind of server", cause)

    class NotFound : SourceProblem("not there any more")

    /** Anything else. [message] is for a report, not for the screen; [code] is the server's, if that is what it is. */
    class Broken(message: String, cause: Throwable? = null, val code: Int? = null) : SourceProblem(message, cause)
}
