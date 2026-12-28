package org.bookduet.store

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** A book the reader doesn't have: seen in a shop, in a free library or in a list of suggestions. */
@Entity(tableName = "elsewhere", indices = [Index("key", unique = true)])
data class Other(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** What the place it comes from calls it. */
    val key: String,
    val title: String,
    val author: String,
    val series: String? = null,
    val seriesNumber: Double? = null,
    val language: String? = null,
    val cover: String? = null,
    /** Whether it can be had for nothing. */
    val free: Boolean = false
)

/** A list of the reader's own. [wanted] is the one that is always there: what they want to read. */
@Entity(tableName = "lists")
data class BookList(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val wanted: Boolean = false,
    val madeAt: Long
)

/** A book on a list: one of the reader's own, or one they don't have. */
@Entity(
    tableName = "listed",
    foreignKeys = [
        ForeignKey(BookList::class, ["id"], ["list"], onDelete = ForeignKey.CASCADE),
        ForeignKey(Work::class, ["id"], ["work"], onDelete = ForeignKey.CASCADE),
        ForeignKey(Other::class, ["id"], ["other"], onDelete = ForeignKey.CASCADE)
    ],
    indices = [Index("list", "work", "other", unique = true), Index("work"), Index("other")]
)
data class Listed(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val list: Long,
    val work: Long? = null,
    val other: Long? = null,
    val addedAt: Long
)

enum class TasteKind { Genre, Author, Theme }

/** Something the reader likes, or never wants to see. */
@Entity(tableName = "tastes", indices = [Index("kind", "name", unique = true)])
data class Taste(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: TasteKind,
    val name: String,
    val liked: Boolean
)

/** A reading history brought from elsewhere. */
@Entity(tableName = "imports")
data class Import(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** The format it came in. */
    val format: String,
    /** Where it came from, as shown: "Kindle". */
    val from: String,
    val at: Long,
    /** False until the reader has said what counts. */
    val done: Boolean = false
) {
    companion object {
        /** The [format] of the books the reader picked by hand as liked. */
        const val Liked = "liked"

        /** The [format] of what the reader said here of books they don't have: read, rated, or not for them. */
        const val Said = "said"
    }
}

enum class Match {
    None,
    Unsure,
    Found,

    /** The reader said it isn't what we thought. Counted with [None], and never asked about again. */
    Refused
}

/** One book of an [Import]. */
@Entity(
    tableName = "past",
    foreignKeys = [ForeignKey(Import::class, ["id"], ["import"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("import"), Index("same", "import", unique = true), Index("work"), Index("gaveTo")]
)
data class Past(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val import: Long,
    val title: String,
    val author: String,
    val isbn: String? = null,
    val series: String? = null,
    /** One on each line, as in [Work.genres]. */
    val genres: String? = null,
    val startedAt: Long? = null,
    val finishedAt: Long? = null,
    /** Also when nobody wrote down the day. */
    val finished: Boolean = finishedAt != null,
    val opened: Boolean = false,
    /** Read or listened to, when the history says so. */
    val minutes: Int? = null,
    /** Out of 5. */
    val stars: Double? = null,
    val forChildren: Boolean = false,
    /** Whether it may shape suggestions. */
    val counts: Boolean = true,
    val match: Match = Match.None,
    /** The reader's own copy it is, when they have one. */
    val work: Long? = null,
    /** What our server calls it, when it knows it. */
    val key: String? = null,
    /** As in [Work.same]: bringing the same history again finds its own rows by this, and so does a search. */
    val same: String = samenessOf(title, author) ?: plainText(title),
    /**
     * The work whose [Reading] and [Sitting]s have what it knows: the reader's own, or one that waits in case the book
     * ever comes. Null while the book doesn't count.
     */
    val gaveTo: Long? = null,
    /** What it wrote into that [Reading], so that undoing takes back only that. */
    val gaveStart: Long? = null,
    val gaveFinish: Long? = null,
    val gaveStars: Int? = null,
    /** The day the reader had said themselves, before [gaveFinish] took its place. */
    val tookFinish: Long? = null
)

/** When a book of an [Import] was read or heard. The [Sitting]s of the reader have a copy while the book counts. */
@Entity(
    tableName = "past_sittings",
    primaryKeys = ["import", "same", "kind", "startedAt"],
    foreignKeys = [ForeignKey(Import::class, ["id"], ["import"], onDelete = ForeignKey.CASCADE)]
)
data class PastSitting(
    val import: Long,
    /** As in [Past.same]. */
    val same: String,
    val kind: PlaceKind,
    val startedAt: Long,
    val endedAt: Long,
    val millis: Long,
    /** As in [Sitting.utcOffset]. */
    val utcOffset: Int
)

/** What was marked in a book of an [Import], until it is known which of the reader's own books that is. */
@Entity(
    tableName = "past_notes",
    primaryKeys = ["import", "id"],
    foreignKeys = [ForeignKey(Import::class, ["id"], ["import"], onDelete = ForeignKey.CASCADE)]
)
data class PastNote(
    val import: Long,
    /** The same for the same words in the same book. */
    val id: String,
    /** As in [Past.same]. */
    val same: String,
    val text: String?,
    val note: String?,
    val madeAt: Long
)

/** What the reader doesn't want to see again in suggestions: a row, or a book. */
@Entity(tableName = "hidden", primaryKeys = ["kind", "key"])
data class Hidden(val kind: String, val key: String, val at: Long) {
    companion object {
        /** The [kind] of a row of Discover. */
        const val Row = "row"
    }
}

/** A source the reader has connected. Passwords and keys are never in here. */
@Entity(tableName = "connected")
data class Connected(
    @PrimaryKey val id: String,
    /** What the kind of source calls itself. */
    val kind: String,
    val name: String,
    val address: String? = null,
    val user: String? = null,
    /** What only this kind of source needs, as it wrote it. */
    val options: String? = null,
    val addedAt: Long,
    val checkedAt: Long? = null,
    /** What went wrong the last time it was checked. */
    val problem: String? = null
)

/** A file that was found but can't be opened, and why. */
@Entity(tableName = "refused", primaryKeys = ["source", "key"])
data class Refused(
    val source: String,
    val key: String,
    val name: String,
    val why: Why,
    /** What could still be read of it, to look for the book elsewhere. */
    val title: String? = null,
    val author: String? = null
) {
    enum class Why {
        ProtectedByAmazon,
        ProtectedByAdobe,

        /** By another shop, or with a password. */
        Protected,
        Damaged
    }
}

enum class SavingState { Waiting, Running, Failed }

/** A copy on its way to the phone. It is gone from here once it is in [Copy.saved]. */
@Entity(
    tableName = "saving",
    foreignKeys = [ForeignKey(Copy::class, ["id"], ["copy"], onDelete = ForeignKey.CASCADE)]
)
data class Saving(
    @PrimaryKey val copy: Long,
    val state: SavingState,
    val bytes: Long = 0,
    val of: Long? = null,
    val askedAt: Long
)

/** An answer from the network, kept so that a screen has something to show without it. */
@Entity(tableName = "answers")
data class Answer(@PrimaryKey val question: String, val body: String, val at: Long)

@Entity(tableName = "settings")
data class Setting(@PrimaryKey val name: String, val value: String)
