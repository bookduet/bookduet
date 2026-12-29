package org.bookduet.library

import java.util.Locale
import kotlinx.coroutines.flow.Flow

/** A voice made by a machine. */
sealed interface ReadingVoice {
    /** Names it in the reader's choices. */
    val id: String

    /** Whether one can hear it before choosing. */
    val hasSample: Boolean

    data class OnServer(
        val source: String,
        val voice: String,
        val name: String,
        val about: String?,
        override val hasSample: Boolean
    ) : ReadingVoice {
        override val id get() = "server $source $voice"

        fun asVoice() = Voice.Server(source, voice)
    }

    /**
     * Phones name theirs in a way only a machine can read: the screens number them. One that isn't [offline] sends the
     * text to its maker, and is [allowed] to as [Choices.AiOutside] says.
     */
    data class OnPhone(val name: String, val offline: Boolean, val allowed: Boolean = true) : ReadingVoice {
        override val id get() = "phone $name"
        override val hasSample get() = allowed
    }
}

/**
 * The voices for one language. [chosen] reads its books: null when there is none, or while that isn't known, before
 * [all] have been asked.
 */
data class VoicesFor(
    val onServer: List<ReadingVoice.OnServer>,
    val onPhone: List<ReadingVoice.OnPhone>,
    val chosen: ReadingVoice?,
    val all: Boolean,
    /** The servers that didn't say now which voices they have. */
    val away: Set<String> = emptySet()
) {
    /** The voice of a server that reads a book whose reader chose [last] for it. */
    fun onServerAfter(last: Voice?): ReadingVoice.OnServer? = onServer.find { it.asVoice() == last }
        ?: onServer.find { it == chosen } ?: onServer.firstOrNull()

    /** Why the phone can't read this language. Null when it can, and as long as that isn't known. */
    val phoneSilence: WhySilent? get() = when {
        !all || onPhone.any { it.allowed } -> null
        onPhone.isEmpty() -> WhySilent.NoVoice
        else -> WhySilent.OnlineVoice
    }

    fun chosenIn(reader: ListenChoices.Reader): ReadingVoice? = when (reader) {
        ListenChoices.Reader.Server -> chosen as? ReadingVoice.OnServer ?: onServer.firstOrNull()
        ListenChoices.Reader.Phone -> chosen as? ReadingVoice.OnPhone ?: onPhone.find { it.allowed }
    }
}

/** The voices that can read a book aloud when nobody has. */
interface Voices {
    /** Whether the reader has a server that makes them. */
    val fromServer: Flow<Boolean>

    /** First the voices known from before, then also those a server names now. */
    fun of(language: String): Flow<VoicesFor>

    suspend fun choose(language: String, voice: ReadingVoice)

    /** Who reads from now on in every language, whatever was chosen for one. */
    suspend fun choose(reader: ListenChoices.Reader)

    /** Says a few words in [language]. Throws what [org.bookduet.sources.SourceProblem] says when it can't. */
    suspend fun hear(language: String, voice: ReadingVoice)
}

/** A book as a server's voice reads it, chapter by chapter, and what of it is on the phone. */
data class Narrated(
    val source: String,
    val voices: List<ReadingVoice.OnServer>,
    val voice: String,
    val chapters: List<Chapter>,
    val server: Server = Server.There,
    val ahead: Ahead = Ahead.Unknown,
    /** Whether anything of it is on the phone, and be it a part of a chapter. */
    val hasSaved: Boolean = false
) {
    enum class Server { Asked, There, Away }

    /** Whether the server reads the whole book ahead: [Unknown] until it says, [Never] when it doesn't know how to. */
    enum class Ahead { Unknown, Never, No, AtNight, Waiting, Making, Ready }

    /** Nothing else can be heard than what is on the phone. */
    val onlySaved: Boolean get() = server == Server.Away

    /** [number] counts from 0. [atMillis] is where it starts when this voice plays the book. */
    data class Chapter(val number: Int, val title: String?, val minutes: Int?, val atMillis: Long, val state: State)

    sealed interface State {
        /** [made] says how much of it is ready there, from 0 to 1. */
        data class OnServer(val made: Double = 0.0) : State
        data object Waiting : State

        /** [made] from 0 to 1. */
        data class Coming(val made: Double) : State
        data object Saved : State

        /** It was asked for, and something went wrong. */
        data object Failed : State
    }

    val allSaved: Boolean get() = chapters.isNotEmpty() && chapters.all { it.state == State.Saved }
}

interface Narrations {
    /**
     * Null when no server of the reader's has a voice for the language of [work], or it has no text. It ends with a
     * [org.bookduet.sources.SourceProblem] when the text can't be fetched.
     */
    fun of(work: Long): Flow<Narrated?>

    /** Lets another voice read [work] from now on. */
    suspend fun choose(work: Long, voice: ReadingVoice.OnServer)

    /** Has [chapters] made and brings them to the phone, one after the other, also when the screen is left. */
    suspend fun save(work: Long, chapters: List<Int>)

    suspend fun stop(work: Long, chapter: Int)

    /**
     * Has the server read all of [work] ahead, only [atNight] if so wished. It goes on without the phone, and can
     * [bring] the chapters there as they are made. Throws a [org.bookduet.sources.SourceProblem] when the server can't
     * be asked.
     */
    suspend fun make(work: Long, atNight: Boolean, bring: Boolean)

    /** What is made stays there. Throws as [make] does. */
    suspend fun stopMaking(work: Long)

    /** Takes what was saved of [work] from the phone. */
    suspend fun remove(work: Long)
}

/** "ru" for "ru-RU" and for "rus": sources write languages in their own ways. */
fun shortLanguage(language: String): String {
    val own = Locale.forLanguageTag(language).language
    if (own.length != LongCode) return own.ifEmpty { language.lowercase() }
    return Locale.getISOLanguages().find { Locale.forLanguageTag(it).isO3Language == own } ?: own
}

private const val LongCode = 3
