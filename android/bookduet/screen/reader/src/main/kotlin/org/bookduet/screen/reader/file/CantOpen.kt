package org.bookduet.screen.reader.file

/** Why a book doesn't open, in the ways the reader can do something about. */
enum class Why {
    /** The file isn't there any more. */
    Gone,

    /** It is on a server that doesn't answer. */
    NoAnswer,
    Protected,
    Damaged,

    /** A comic packed as RAR or 7z. */
    Rar,

    /** Amazon's newest format. */
    Kfx,
    Unknown,

    /** There is an audiobook, but no text. */
    OnlyAudio,

    /** Android's web view is too old. */
    OldWebView
}

class CantOpen(val why: Why, cause: Throwable? = null) : Exception(why.name, cause)
