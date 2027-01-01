package org.bookduet.server

import kotlinx.serialization.Serializable
import org.bookduet.store.worthOf

// What the app and our server say to each other. docs/bookduet/api has a sample of each, which the tests of both
// sides read, so that neither can change alone. A field that may be missing has a value here for when it is.

/** How a book is named to the server. The more of it is known, the surer the match. */
@Serializable
data class BookName(
    val title: String,
    val author: String,
    val isbn: String? = null,
    val language: String? = null,
    /** What the server called it before. Then the rest isn't looked at. */
    val key: String? = null
)

@Serializable
data class ScoreOf(val key: String, val score: Double, val ratings: Int)

/** POST scores. With [look] false the sites aren't asked: for the many books nobody is looking at. */
@Serializable
data class ScoresAsked(val books: List<BookName>, val look: Boolean = true)

/** In the order asked. Null for a book nobody rated. */
@Serializable
data class Scores(
    val scores: List<ScoreOf?>,
    /** The places in the question of those that sites are still asked about. */
    val looking: List<Int> = emptyList(),
    /** The places of those that every site has answered about: of the others it isn't known that nobody rated them. */
    val settled: List<Int> = emptyList()
)

/** POST sites: what each site says of a book. With [again] those that had no rating are asked once more. */
@Serializable
data class SitesAsked(val book: BookName, val again: Boolean = false)

@Serializable
data class Sites(val sites: List<Site>) {
    @Serializable
    data class Site(val id: String, val name: String, val reply: Reply, val at: Long? = null)

    /** Why there is no rating: nobody gave one, it doesn't have the book, it wasn't asked yet, or it can't be. */
    @Serializable
    enum class Reply { Rated, Unrated, Missing, NotYet, Silent, Off, SignIn }
}

/** GET library: how far the server is with looking up all its books. Only its owner is told. */
@Serializable
data class Library(val on: Boolean, val done: Int, val all: Int, val daysLeft: Int)

/** PUT library */
@Serializable
data class LibraryChange(val on: Boolean)

/** POST score: everything behind one. */
@Serializable
data class ScoreDetails(
    val key: String,
    val score: Double,
    val ratings: Int,
    val typical: Double,
    val sources: List<OfSource>,
    val narrations: List<Narration> = emptyList()
) {
    @Serializable
    data class OfSource(
        val id: String,
        val name: String,
        val value: Double,
        val outOf: Int,
        val ratings: Int,
        /** The same on our scale. */
        val ours: Double,
        val address: String? = null
    )

    @Serializable
    data class Narration(
        val narrator: String,
        val score: Double,
        val ratings: Int,
        val minutes: Int? = null,
        val shop: String? = null
    )
}

/** A book the server talks about, whether or not the reader has it. */
@Serializable
data class KnownBook(
    val key: String,
    val title: String,
    val author: String,
    val series: String? = null,
    val number: Double? = null,
    val language: String? = null,
    val year: Int? = null,
    val cover: String? = null,
    val score: Double? = null,
    val ratings: Int = 0,
    val audio: Boolean = false,
    /** For children, and no book that others read too. */
    val children: Boolean = false,
    val minutes: Int? = null,
    /** Names of the shops that have it. */
    val shops: List<String> = emptyList(),
    /** What else it is called in this language. */
    val names: List<Name> = emptyList(),
    /** Why it is suggested, in words that follow "You liked". Null outside suggestions. */
    val because: List<String> = emptyList(),
    val themes: List<String> = emptyList()
) {
    @Serializable
    data class Name(val title: String, val author: String)

    /** Where it stands among the best. Null when nobody rated it. */
    val worth: Double? get() = score?.let { worthOf(it, ratings) }

    /** Every title and author the reader's own may have. */
    val called: List<Pair<String, String>> get() = listOf(title to author) + names.map { it.title to it.author }
}

@Serializable
data class KnownAuthor(
    val name: String,
    val books: Int,
    val score: Double? = null,
    /** Over all of their books. */
    val ratings: Int = 0
) {
    val worth: Double? get() = score?.let { worthOf(it, ratings) }
}

/** GET search */
@Serializable
data class Found(
    val books: List<KnownBook>,
    val authors: List<KnownAuthor> = emptyList(),
    /** Names close to what was typed, when nothing was found. */
    val meant: List<KnownAuthor> = emptyList()
)

/** GET best, GET new and GET bestsellers' lists */
@Serializable
data class BookList(
    val id: String,
    val name: String,
    val books: List<KnownBook>,
    val updatedAt: Long? = null,
    /** How many there are in all. */
    val count: Int = books.size
)

@Serializable
data class BookLists(val lists: List<BookList>)

/** GET authors */
@Serializable
data class Authors(val authors: List<KnownAuthor>)

/** GET author: what isn't the reader's yet is the app's to work out. */
@Serializable
data class AuthorBooks(val name: String, val books: List<KnownBook>)

/** GET series */
@Serializable
data class SeriesBooks(val name: String, val author: String, val books: List<KnownBook>)

/** POST about */
@Serializable
data class About(
    val key: String,
    val text: String? = null,
    val genres: List<String> = emptyList(),
    val pages: Int? = null,
    val year: Int? = null,
    val language: String? = null,
    val alike: List<KnownBook> = emptyList()
)

/** POST offers */
@Serializable
data class OffersAsked(val book: BookName, val country: String, val shops: List<String> = emptyList())

@Serializable
data class Offers(val books: List<Offer>, val audiobooks: List<Offer>)

@Serializable
data class Offer(
    val shop: String,
    val name: String,
    val address: String,
    /** As the shop writes it. Null when it has to be looked at there. */
    val price: String? = null,
    val rights: Rights,
    val title: String? = null,
    val narrator: String? = null,
    val minutes: Int? = null
)

/** What one really gets for the money. */
@Serializable
enum class Rights { Kept, KeptIfUnprotected, TheirAppOnly }

/** POST suggestions. The taste goes with it: the server keeps none of it. */
@Serializable
data class SuggestionsAsked(
    val taste: TasteSent,
    val country: String,
    val languages: List<String>,
    /** Only from these, when suggesting among the reader's own. */
    val among: List<BookName>? = null
)

@Serializable
data class TasteSent(
    val words: String = "",
    val likes: List<Named> = emptyList(),
    val never: List<Named> = emptyList(),
    /** From 0, only what fits, to 3, mostly what many people read. */
    val popular: Int = 2,
    val past: List<PastSent> = emptyList(),
    val hidden: List<String> = emptyList()
) {
    @Serializable
    data class Named(
        /** "Genre", "Author" or "Theme": London may be any of them. */
        val kind: String,
        val name: String
    )
}

@Serializable
data class PastSent(val book: BookName, val stars: Double? = null, val finished: Boolean = false, val at: Long? = null)

@Serializable
data class Suggestions(
    val rows: List<Row>,
    /** The genres it found in the words that were sent. */
    val genres: List<String> = emptyList()
) {
    @Serializable
    data class Row(
        val id: String,
        val kind: Kind,
        /** What the row is about: the book for [Kind.BecauseOf], the genre for [Kind.Genre]. */
        val about: String? = null,
        val books: List<KnownBook>
    )

    @Serializable
    enum class Kind { BecauseOf, LovedInGenres, Genre, Short, Pick, NowAsAudio, NewByAuthors, FromListInShops }
}

/** POST match */
@Serializable
data class MatchAsked(val books: List<BookName>)

@Serializable
data class Matches(val matches: List<Match>) {
    /** [sure] false asks the reader; [book] null when nothing fits, or not yet: then it is [waiting] for the sites. */
    @Serializable
    data class Match(val book: KnownBook? = null, val sure: Boolean = false, val waiting: Boolean = false)
}

/** GET sources */
@Serializable
data class InfoSources(val sources: List<InfoSource>)

@Serializable
data class InfoSource(
    val id: String,
    val name: String,
    val kind: Kind,
    val on: Boolean,
    /** Reads pages without the site's blessing: off until the reader has read why. */
    val unofficial: Boolean = false,
    val narration: Boolean = false,
    /** Gives feelings, not numbers. */
    val reactionsOnly: Boolean = false,
    val needsLogin: Boolean = false,
    val signedIn: Boolean = false,
    /** Of an unofficial one: whether it is asked about books in lists too, not only opened ones. */
    val lists: Boolean = false,
    /** Countries it sells in or knows; empty for all. */
    val countries: List<String> = emptyList()
) {
    @Serializable
    enum class Kind { Ratings, Shop }
}

/** PUT sources/{id} */
@Serializable
data class SourceChange(
    val on: Boolean? = null,
    val country: String? = null,
    val token: String? = null,
    val lists: Boolean? = null
)

/** Answers [PlacesAsked]. */
@Serializable
data class DevicePlaces(val places: List<DevicePlace>, val finished: Finished? = null)

/**
 * POST places: sends [places] and [finished], if any, and is told all there are. Of two places of one device in one
 * kind the later is kept, and so is what was said last about the book's being finished, on whichever device.
 */
@Serializable
data class PlacesAsked(
    val book: BookName,
    /** The time on this phone, so that a wrong clock does no harm. The answer's times are by the same clock. */
    val now: Long,
    val places: List<DevicePlace> = emptyList(),
    val finished: Finished? = null
)

/** Whether the reader has finished the book: [at] when, and null when they have opened it again. */
@Serializable
data class Finished(val at: Long? = null, val saidAt: Long)

@Serializable
data class DevicePlace(
    val device: String,
    val name: String,
    /** "text" or "audio" */
    val kind: String,
    val fraction: Double,
    val at: String? = null,
    val page: Int? = null,
    val chapter: String? = null,
    val seenAt: Long
)

/** GET backup: the zip the phone wrote, in Base64. */
@Serializable
data class Backup(val at: Long, val body: String)

/**
 * PUT backup. The server only looks whether the zip is whole and how much is in it: an almost empty one never takes the
 * place of the last good one, unless the reader said so.
 */
@Serializable
data class BackupSent(
    val at: Long,
    /** The reader agreed that it takes the place of another phone's. */
    val replacing: Boolean,
    val body: String
)

/**
 * GET voices: who can read a book aloud. None when the server has no program for it. One that doesn't say that it
 * [learns] words is too old for them, and refuses a question that names a book. One that doesn't say that it [joins]
 * sentences refuses a question with a paragraph.
 */
@Serializable
data class Voices(val voices: List<ServerVoice>, val learns: Boolean = false, val joins: Boolean = false)

@Serializable
data class ServerVoice(val id: String, val name: String, val language: String, val about: String)

/**
 * POST voices/{id}/say: answered with the sound of it. [book] is the app's own name for the text of the book, for the
 * words that the reader corrected in it. With [tried] it is said once in another way. In its [paragraph], of which a
 * hundred sentences are enough, it is the one [at] this place, and [next] is the first one after that.
 */
@Serializable
data class Say(
    val text: String,
    val book: String? = null,
    val tried: Said? = null,
    val paragraph: List<String>? = null,
    val at: Int? = null,
    val next: String? = null
) {
    @Serializable
    data class Said(val word: String, val said: String)
}

/** PUT voices/corrections: from now on [word] is [said] otherwise in this [book] with its [title], or in all. */
@Serializable
data class Correction(val word: String, val said: String, val book: String? = null, val title: String? = null)

/** POST voices/{id}/readings asks how [word] is said in the text named [book]. */
@Serializable
data class ReadingsRequest(val word: String, val book: String)

/** The answer: how the word is said [now], and the other ways to say it. */
@Serializable
data class Readings(val now: String, val readings: List<String>)

/** PUT made/{key}: has a voice read a whole book ahead. The key is the app's own name for this text and voice. */
@Serializable
data class Make(
    val title: String,
    val author: String,
    val voice: String,
    val atNight: Boolean,
    val chapters: List<Chapter>,
    val book: String? = null
) {
    /** In each of its [paragraphs] are so many of the [sentences]. */
    @Serializable
    data class Chapter(val sentences: List<String>, val title: String? = null, val paragraphs: List<Int>? = null)
}

/** GET made: the books of this reader that a voice reads ahead, or has read. */
@Serializable
data class Made(val books: List<Book>) {
    @Serializable
    data class Book(
        val key: String,
        val title: String,
        val author: String,
        val voice: String,
        val atNight: Boolean,
        val state: State,
        val chapters: List<Chapter>
    )

    /** How many sentences it has, and how many of them are there. */
    @Serializable
    data class Chapter(val sentences: Int, val made: Int, val title: String? = null)

    enum class State { Waiting, Making, Stopped, Ready }
}

/**
 * GET shared: what the server knows of the reader, in short. Each digest is another as soon as something in what it
 * stands for is. The phone compares, and asks for what it needs.
 */
@Serializable
data class SharedNow(
    /** Of this reader on this server. With another one nothing was shared before. */
    val id: String,
    val taste: SharedTaste,
    val histories: List<History>,
    /** Histories that were here, and that the reader took out. */
    val removed: List<Long>,
    /** Of what [SharedHistory] answers for "said": the books the reader said they read, one by one. */
    val said: String,
    val opinions: String
) {
    @Serializable
    data class History(val id: Long, val format: String, val digest: String)
}

/** PUT taste sends the same. */
@Serializable
data class SharedTaste(
    val words: String,
    val likes: List<TasteSent.Named>,
    val never: List<TasteSent.Named>,
    val popular: Int
)

/**
 * GET shared/histories/{id} and shared/said. POST shared/histories and PUT to either address send it whole: a book that
 * isn't in it is no longer in the history.
 */
@Serializable
data class SharedHistory(
    val format: String,
    /** What the reader called the file, or nothing when only the format tells where it is from. */
    val name: String,
    val buys: Boolean,
    val books: List<SharedBook>,
    /** Only in answers. */
    val digest: String? = null,
    /** Only with PUT: the digest of what was changed. The server refuses with 409 when it has something else now. */
    val based: String? = null
)

/** The answer to who sent a [SharedHistory]. */
@Serializable
data class SharedAs(val digest: String, val id: Long? = null)

@Serializable
data class SharedBook(
    val title: String,
    val author: String,
    val finished: Boolean,
    val opened: Boolean,
    val forChildren: Boolean,
    val counts: Boolean,
    val genres: List<String> = emptyList(),
    val sittings: List<Sitting> = emptyList(),
    val isbn: String? = null,
    val series: String? = null,
    /** As "2025-05-03". */
    val startedOn: String? = null,
    val finishedOn: String? = null,
    /** Out of 5. */
    val stars: Double? = null,
    val minutes: Int? = null,
    /** From the server only when the reader said there which book it is. */
    val key: String? = null
) {
    @Serializable
    data class Sitting(val startedAt: Long, val endedAt: Long, val millis: Long, val heard: Boolean)
}

/** POST shared/opinions: asks for all that the reader thinks of books, and what the server calls [books]. */
@Serializable
data class OpinionsAsked(val books: List<BookName>)

/** The answer. The [keys] are in the order of the question, and null for a name that says nothing. */
@Serializable
data class Opinions(val books: List<Opinion>, val keys: List<String?> = emptyList())

/** PUT shared/opinions: from now on it is so. The answer is what the server has of these books then. */
@Serializable
data class OpinionsKept(val books: List<Opinion>)

/** What the reader gave a book, out of 5, and whether it is "not for me". */
@Serializable
data class Opinion(
    val key: String,
    val isOut: Boolean,
    val stars: Double? = null,
    /** Only from the server. */
    val title: String? = null,
    val author: String? = null
)

/** PUT shared/home: what Home on the phone is made of, from the top. The website offers to copy it. */
@Serializable
data class SharedHome(val parts: List<String>)
