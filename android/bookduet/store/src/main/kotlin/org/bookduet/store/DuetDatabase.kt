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
    views = [KeptOut::class],
    version = 2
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
                .addMigrations(ToSecond).build()

        /** When a score was asked for, and what a book is called. By hand, as Room would copy all books. */
        private val ToSecond = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE works ADD COLUMN scoredAt INTEGER")
                db.execSQL("ALTER TABLE works ADD COLUMN called TEXT")
                db.execSQL("CREATE INDEX index_works_called ON works (called)")
            }
        }
    }
}
