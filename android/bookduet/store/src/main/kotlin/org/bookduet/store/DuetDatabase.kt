package org.bookduet.store

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * Everything the phone remembers. A change of the tables needs a new version and a migration with a test: there is no
 * other copy of what is in here, so it is never emptied to make an upgrade easier.
 */
@Database(entities = [Work::class, Copy::class, Words::class], version = 1)
abstract class DuetDatabase : RoomDatabase() {

    abstract fun books(): Books

    companion object {
        fun open(context: Context): DuetDatabase =
            Room.databaseBuilder(context, DuetDatabase::class.java, "bookduet.db").build()
    }
}
