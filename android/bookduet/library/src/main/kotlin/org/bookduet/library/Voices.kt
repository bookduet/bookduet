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
    /** Whether a server didn't say now which voices it has. */
    val away: Boolean = false
) {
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

/** What a server's voice has read of a book, chapter by chapter, and what of it is on the phone. */
data class Narrated(
    val source: String,
    val voices: List<ReadingVoice.OnServer>,
    val voice: String,
    val chapters: List<Chapter>,
    val server: Server = Server.There
) {
    /** Whether the server says so now, or the phone remembers it. It is [Gone] when it can't read the book any more. */
    enum class Server { Asked, There, Away, Gone }

    /** Nothing else can be heard than what is on the phone. */
    val onlySaved: Boolean get() = server == Server.Away || server == Server.Gone

    /** [atMillis] is where it starts when this voice plays the book. */
    data class Chapter(val number: Int, val title: String, val minutes: Int?, val atMillis: Long, val state: State)

    sealed interface State {
        data object OnServer : State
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
     * Null when no server of the reader's has the text of [work] and a voice for its language. It ends with a
     * [org.bookduet.sources.SourceProblem] when the server can't be reached and nothing is known from before.
     */
    fun of(work: Long): Flow<Narrated?>

    /** Lets another voice read [work] from now on. */
    suspend fun choose(work: Long, voice: ReadingVoice.OnServer)

    /** Has [chapters] made and brings them to the phone, one after the other, also when the screen is left. */
    suspend fun save(work: Long, chapters: List<Int>)

    suspend fun stop(work: Long, chapter: Int)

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
