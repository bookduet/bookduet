package org.bookduet.library

import androidx.annotation.StringRes
import kotlinx.coroutines.flow.Flow

/** Why no voice can read a book. [text] says so to the reader. */
enum class WhySilent(@StringRes val text: Int) {
    /** A comic, or a book of photographs. */
    Pictures(R.string.silent_pictures),

    /** A PDF made of photographs of pages. */
    Scan(R.string.silent_scan),

    /** Locked by the shop it is from. */
    Locked(R.string.silent_locked),

    /** A PDF, on a version of Android that doesn't tell what is in it. */
    OldAndroid(R.string.silent_old_android),

    /** The phone has no voice for its language. */
    NoVoice(R.string.silent_no_voice),

    /** It has one, which would send the text to its maker, and the reader doesn't allow that. */
    OnlineVoice(R.string.silent_online_voice),

    Damaged(R.string.silent_damaged),

    /** The app can't open it, neither to read nor to hear. */
    Format(R.string.silent_format)
}

/** Whether a book can be listened to. */
sealed interface Hearing {
    /** There is a narrator, or the phone's voice can read it. */
    data object Yes : Hearing

    /** Only a voice of the reader's server can. */
    data object OnServer : Hearing

    data class No(val why: WhySilent) : Hearing
}

/** Knows which books can be listened to, so that nobody is offered one that can't. */
interface Aloud {
    /** Why the phone can't read the book aloud, whatever its voices. Null when it can, as far as is known. */
    fun silence(work: Long): Flow<WhySilent?>

    /**
     * What isn't known yet isn't said. A book whose file has to be fetched to tell counts as one that can be heard,
     * unless that is the [open] copy: then its file is here, whether it is kept or not.
     */
    fun of(work: Long, open: Long? = null): Flow<Hearing>
}
