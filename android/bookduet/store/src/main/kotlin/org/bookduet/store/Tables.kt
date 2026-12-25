package org.bookduet.store

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey

/** A book as the reader thinks of it, however many copies there are. */
@Entity(tableName = "works", indices = [Index("sortTitle"), Index("sortAuthor", "sortTitle"), Index("addedAt")])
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
)

/** One file of a work in one source. A source that has a book in three formats has three copies of it. */
@Entity(
    tableName = "copies",
    foreignKeys = [ForeignKey(Work::class, ["id"], ["work"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("work"), Index("source", "key", "format", unique = true)],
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
)

/** The words of a work that search looks in. The row has the number of its work. */
@Fts4
@Entity(tableName = "words")
internal data class Words(@PrimaryKey @ColumnInfo(name = "rowid") val work: Long, val text: String)
