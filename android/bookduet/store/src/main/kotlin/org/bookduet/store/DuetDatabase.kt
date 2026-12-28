package org.bookduet.store

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Everything the phone remembers. A change of the tables needs a new version and a migration with a test: there is no
 * other copy of what is in here, so it is never emptied to make an upgrade easier.
 */
@Database(
    entities = [
        Work::class, Copy::class, Words::class, Reading::class, Place::class, Mark::class, Sitting::class,
        Other::class, BookList::class, Listed::class, Taste::class, Import::class, Past::class,
        PastNote::class, Hidden::class, Connected::class, Refused::class, Saving::class, Answer::class, Setting::class,
        FolderFile::class, Exchanged::class
    ],
    views = [KeptOut::class, Finished::class],
    version = 3
)
@Suppress("TooManyFunctions") // One for each table.
abstract class DuetDatabase : RoomDatabase() {

    abstract fun books(): Books
    abstract fun readings(): Readings
    abstract fun places(): Places
    abstract fun marks(): Marks
    abstract fun sittings(): Sittings
    abstract fun others(): Others
    abstract fun lists(): Lists
    abstract fun tastes(): Tastes
    abstract fun imports(): Imports
    abstract fun pastBooks(): PastBooks
    abstract fun connections(): Connections
    abstract fun savings(): Savings
    abstract fun answers(): Answers
    abstract fun nexts(): Nexts
    abstract fun settings(): SettingRows
    abstract fun stats(): Stats
    abstract fun folderFiles(): FolderFiles
    abstract fun copying(): Copying
    abstract fun news(): NewsRows
    abstract fun exchanges(): Exchanges

    companion object {
        fun open(context: Context): DuetDatabase =
            Room.databaseBuilder(context, DuetDatabase::class.java, "bookduet.db")
                .addMigrations(ToSecond, ToThird).build()

        /** When a score was asked for, and what a book is called. By hand, as Room would copy all books. */
        private val ToSecond = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE works ADD COLUMN scoredAt INTEGER")
                db.execSQL("ALTER TABLE works ADD COLUMN called TEXT")
                db.execSQL("CREATE INDEX index_works_called ON works (called)")
            }
        }

        /** Where a book stands among the best, no more file names for authors, and what counts as finished. */
        private val ToThird = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE works ADD COLUMN worth REAL")
                db.execSQL(
                    "UPDATE works SET worth = (score * ratings + 3500) / (ratings + 1000) WHERE score IS NOT NULL"
                )
                db.execSQL("DROP INDEX index_works_gone_genres_score_ratings_language")
                db.readableGenres()
                db.readableTastes()
                db.execSQL("CREATE INDEX index_works_gone_worth ON works (gone ASC, worth DESC)")
                db.execSQL(
                    "CREATE INDEX index_works_gone_genres_worth_language ON works (gone, genres, worth, language)"
                )
                db.noAuthors().forEach { db.forgetAuthor(it) }
                db.execSQL("CREATE VIEW `finished` AS $FinishedSql")
            }

            /** All at once, while no index has to follow: a large library has 150,000 books, but few sets of genres. */
            private fun SupportSQLiteDatabase.readableGenres() {
                execSQL("CREATE TEMP TABLE named (old TEXT PRIMARY KEY, new TEXT) WITHOUT ROWID")
                strings("SELECT DISTINCT genres FROM works WHERE genres IS NOT NULL")
                    .map { it to genresIn(it.lines()).joinToString("\n") }.filter { (old, new) -> old != new }
                    .forEach { (old, new) ->
                        execSQL("INSERT INTO named VALUES (?, ?)", arrayOf<Any?>(old, new.ifEmpty { null }))
                    }
                execSQL(
                    "UPDATE works SET genres = (SELECT new FROM named WHERE old = genres) " +
                        "WHERE genres IN (SELECT old FROM named)"
                )
                execSQL("DROP TABLE named")
            }

            /** See [readable]. */
            private fun SupportSQLiteDatabase.readableTastes() = listOf(true, false).forEach { liked ->
                strings("SELECT name FROM tastes WHERE kind = 'Genre' AND liked = ${if (liked) 1 else 0}")
                    .associateWith { code -> Taste(0, TasteKind.Genre, code, liked).readable().map { it.name } }
                    .filter { (old, new) -> new != listOf(old) }.forEach { (old, new) ->
                        new.forEach {
                            execSQL(
                                "INSERT OR IGNORE INTO tastes (kind, name, liked) VALUES ('Genre', ?, ?)",
                                arrayOf<Any?>(it, if (liked) 1 else 0)
                            )
                        }
                        execSQL("DELETE FROM tastes WHERE kind = 'Genre' AND name = ?", arrayOf(old))
                    }
            }

            /** Also of books that are gone: when they come back they have none, and are found by that. */
            private fun SupportSQLiteDatabase.noAuthors(): List<String> =
                query(AuthorsSql).use { rows ->
                    generateSequence { if (rows.moveToNext()) rows.getString(0) to rows.getString(1) else null }
                        .filter { authorIn(it.second).isEmpty() }.map { it.first }.toList()
                }

            private val AuthorsSql =
                "SELECT sortAuthor, min(author) FROM works WHERE gone IN (0, 1) GROUP BY sortAuthor"

            private fun SupportSQLiteDatabase.strings(question: String): List<String> = query(question).use { rows ->
                generateSequence { if (rows.moveToNext()) rows.getString(0) else null }.toList()
            }

            private fun SupportSQLiteDatabase.forgetAuthor(sortAuthor: String) = execSQL(
                "UPDATE works SET author = '', sortAuthor = '', same = NULL WHERE gone IN (0, 1) AND sortAuthor = ?",
                arrayOf(sortAuthor)
            )
        }
    }
}
