package org.bookduet.store

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.Index.Order as Direction
import androidx.room.PrimaryKey

/** A book as the reader thinks of it, however many copies there are. */
@Entity(
    tableName = "works",
    indices = [
        Index(
            "same"
        ), Index("called"), Index("isbnKey"), Index(
            "gone",
            "sortTitle"
        ), Index(
            "gone",
            "sortAuthor",
            "sortTitle"
        ), Index("gone", "addedAt"), Index("gone", "series", "author", "openedAt"),
        Index("gone", "openedAt", "sortTitle", orders = [Direction.ASC, Direction.DESC, Direction.ASC]),
        Index("gone", "score", "ratings", orders = [Direction.ASC, Direction.DESC, Direction.DESC]),
        Index("gone", "worth", orders = [Direction.ASC, Direction.DESC]),
        // All that looking for books with the same genres reads: see [NearQuery].
        Index("gone", "genres", "worth", "language")
    ]
)
data class Work(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val author: String,
    val series: String? = null,
    val seriesNumber: Double? = null,
    val language: String? = null,
    /** When the first copy came, in milliseconds since 1970. */
    val addedAt: Long,
    val sortTitle: String = plainText(title),
    val sortAuthor: String = plainText(author),
    /** The same for every copy of the book, in any source. */
    val same: String? = samenessOf(title, author),
    /** The same under other names of it, for [isSameBook] to choose from. Null in books an older version stored. */
    val called: String? = calledOf(title),
    val about: String? = null,
    /** One on each line. */
    val genres: String? = null,
    val pages: Int? = null,
    val minutes: Int? = null,
    val year: Int? = null,
    val isbn: String? = null,
    /** The same however the ISBN is written. */
    val isbnKey: String? = isbnKey(isbn),
    /** An address the picture loader opens, or a file on the phone. */
    val cover: String? = null,
    /** When it was last opened. Also in [Reading]; here it sorts a large library without looking there. */
    val openedAt: Long? = null,
    /** Our score, as our server last said it. */
    val score: Double? = null,
    val ratings: Int = 0,
    /** What [worthOf] says of the two, for sorting a large library by it. */
    val worth: Double? = score?.let { worthOf(it, ratings) },
    /** When all who were asked for a score had answered. Then a book without one has no ratings. */
    val scoredAt: Long? = null,
    /** No source has it any more. It stays for what the reader did with it: notes, stars, reading time. */
    val gone: Boolean = false
)

/** One file of a work in one source. A source that has a book in three formats has three copies of it. */
@Entity(
    tableName = "copies",
    foreignKeys = [ForeignKey(Work::class, ["id"], ["work"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("work"), Index("source", "key", "format", unique = true)]
)
data class Copy(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val work: Long,
    /** Which connected source: two servers of the same kind are two sources. */
    val source: String,
    /** What the source calls the book. */
    val key: String,
    /** The format as the source names it, in small letters: "epub", "m4b". */
    val format: String,
    val bytes: Long? = null,
    val narrator: String? = null,
    val minutes: Int? = null,
    val pages: Int? = null,
    val edition: String? = null,
    /** Where it is on this phone. Null while only the source has it. */
    val saved: String? = null,
    /** When the source last said it has it. */
    val seenAt: Long = 0
)

/** Whether [format] is listened to. */
val Copy.isAudio: Boolean get() = format in AudioFormats

/** Every format BookDuet plays, as in [Copy.format]. */
val AudioFormats = setOf("m4b", "m4a", "mp3", "mp4", "aac", "opus", "ogg", "flac", "audio")

/** The words of a work that search looks in. The row has the number of its work. */
@Fts4
@Entity(tableName = "words")
internal data class Words(@PrimaryKey @ColumnInfo(name = "rowid") val work: Long, val text: String)
