package org.bookduet.store

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
abstract class Others {
    @Query("SELECT * FROM elsewhere WHERE id = :id")
    abstract fun of(id: Long): Flow<Other?>

    /** Remembers [other] and says its number, the same one each time. */
    @Transaction
    open suspend fun remember(other: Other): Long {
        val known = byKey(other.key) ?: return insert(other)
        update(other.copy(id = known.id))
        return known.id
    }

    @Query("SELECT * FROM elsewhere WHERE `key` = :key")
    protected abstract suspend fun byKey(key: String): Other?

    @Insert
    protected abstract suspend fun insert(other: Other): Long

    @Update
    protected abstract suspend fun update(other: Other)
}

@Dao
interface Lists {
    @Query("SELECT * FROM lists ORDER BY wanted DESC, madeAt")
    fun all(): Flow<List<BookList>>

    @Query("SELECT * FROM listed WHERE list = :list ORDER BY addedAt DESC")
    fun on(list: Long): Flow<List<Listed>>

    @Insert
    suspend fun make(list: BookList): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun put(books: List<Listed>)

    @Delete
    suspend fun take(books: List<Listed>)

    @Query("DELETE FROM lists WHERE id = :list AND wanted = 0")
    suspend fun delete(list: Long)
}

@Dao
interface Tastes {
    @Query("SELECT * FROM tastes ORDER BY name")
    fun all(): Flow<List<Taste>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(taste: Taste)

    @Query("DELETE FROM tastes WHERE kind = :kind AND name = :name")
    suspend fun delete(kind: TasteKind, name: String)

    @Query("SELECT * FROM hidden")
    fun hidden(): Flow<List<Hidden>>

    @Upsert
    suspend fun hide(hidden: Hidden)

    @Delete
    suspend fun show(hidden: Hidden)
}

@Dao
interface Imports {
    @Query("SELECT * FROM imports ORDER BY at DESC")
    fun all(): Flow<List<Import>>

    @Query("SELECT * FROM past WHERE import = :import ORDER BY author, title")
    fun past(import: Long): Flow<List<Past>>

    @Insert
    suspend fun start(import: Import): Long

    @Update
    suspend fun update(import: Import)

    @Upsert
    suspend fun put(past: List<Past>)

    @Query("DELETE FROM imports WHERE id = :import")
    suspend fun delete(import: Long)
}

data class SourceSize(val source: String, val books: Int, val saved: Int)

@Dao
interface Connections {
    @Query("SELECT * FROM connected ORDER BY addedAt")
    fun all(): Flow<List<Connected>>

    @Query("SELECT * FROM connected WHERE id = :id")
    suspend fun one(id: String): Connected?

    @Upsert
    suspend fun put(connected: Connected)

    /** Says how a check went. A source that was removed meanwhile stays removed. */
    @Query("UPDATE connected SET checkedAt = :at, problem = :problem WHERE id = :id")
    suspend fun checked(id: String, at: Long, problem: String?)

    @Query("UPDATE connected SET options = :options WHERE id = :id")
    suspend fun setOptions(id: String, options: String?)

    /** How many books each source has, and how many of them are on the phone. */
    @Query(
        "SELECT source, count(DISTINCT `key`) AS books, " +
            "count(DISTINCT CASE WHEN saved IS NOT NULL THEN `key` END) AS saved FROM copies GROUP BY source"
    )
    fun sizes(): Flow<List<SourceSize>>

    @Query("DELETE FROM connected WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT * FROM refused ORDER BY name")
    fun refused(): Flow<List<Refused>>

    @Upsert
    suspend fun refuse(files: List<Refused>)

    @Query("DELETE FROM refused WHERE source = :source")
    suspend fun forgetRefused(source: String)
}

@Dao
interface Savings {
    @Query("SELECT * FROM saving ORDER BY askedAt")
    fun all(): Flow<List<Saving>>

    @Upsert
    suspend fun put(saving: Saving)

    /** Only while it is still wanted: what the reader stopped doesn't come back. */
    @Query("UPDATE saving SET state = :state, bytes = :bytes WHERE copy = :copy")
    suspend fun update(copy: Long, state: SavingState, bytes: Long)

    @Query("UPDATE saving SET state = 'Waiting' WHERE state = 'Running'")
    suspend fun pause()

    @Query("DELETE FROM saving WHERE copy = :copy")
    suspend fun delete(copy: Long)
}

@Dao
interface Answers {
    @Query("SELECT * FROM answers WHERE question = :question")
    fun to(question: String): Flow<Answer?>

    @Upsert
    suspend fun put(answer: Answer)

    @Query("DELETE FROM answers WHERE at < :before")
    suspend fun forgetBefore(before: Long)
}

@Dao
interface SettingRows {
    @Query("SELECT * FROM settings")
    fun all(): Flow<List<Setting>>

    @Upsert
    suspend fun put(setting: Setting)

    @Query("DELETE FROM settings WHERE name = :name")
    suspend fun delete(name: String)
}
