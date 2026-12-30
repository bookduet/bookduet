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
        PastNote::class, PastSitting::class, Hidden::class, Connected::class, Refused::class, Saving::class,
        Answer::class, Setting::class, FolderFile::class, Exchanged::class,
        Shared::class
    ],
    views = [KeptOut::class, Finished::class],
    version = 5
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
    abstract fun shared(): SharedRows

    companion object {
        fun open(context: Context): DuetDatabase =
            Room.databaseBuilder(context, DuetDatabase::class.java, "bookduet.db")
                .addMigrations(ToSecond, ToThird, ToFourth, ToFifth).build()

        /** When a score was asked for, and what a book is called. By hand, as Room would copy all books. */
        private val ToSecond = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE works ADD COLUMN scoredAt INTEGER")
                db.execSQL("ALTER TABLE works ADD COLUMN called TEXT")
                db.execSQL("CREATE INDEX index_works_called ON works (called)")
            }
        }

        /** What our own server and the phone both have of the reader. */
        private val ToFifth = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) = db.execSQL(
                "CREATE TABLE shared (`server` TEXT NOT NULL, `what` TEXT NOT NULL, `value` TEXT NOT NULL, " +
                    "PRIMARY KEY(`server`, `what`))"
            )
        }

        /** When the books of a history were read, and books are told apart by better rules. */
        private val ToFourth = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP VIEW IF EXISTS `finished`")
                listOf("genres TEXT", "gaveTo INTEGER", "tookFinish INTEGER").forEach {
                    db.execSQL("ALTER TABLE past ADD COLUMN $it")
                }
                db.execSQL("UPDATE past SET gaveTo = work WHERE gaveFinish IS NOT NULL OR gaveStars IS NOT NULL")
                db.execSQL("CREATE INDEX index_past_gaveTo ON past (gaveTo)")
                db.execSQL(
                    "CREATE TABLE past_sittings (`import` INTEGER NOT NULL, `same` TEXT NOT NULL, " +
                        "`kind` TEXT NOT NULL, `startedAt` INTEGER NOT NULL, `endedAt` INTEGER NOT NULL, " +
                        "`millis` INTEGER NOT NULL, `utcOffset` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`import`, `same`, `kind`, `startedAt`), FOREIGN KEY(`import`) " +
                        "REFERENCES `imports`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL("UPDATE works SET called = NULL")
                db.execSQL("CREATE VIEW `finished` AS $FinishedSql")
            }
        }

        /** Where a book stands among the best, and no more file names for authors. */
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
