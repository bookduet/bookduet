package org.bookduet.store

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Embedded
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

    /** Every list with the number of its books. A book that no source has any more isn't counted. */
    @Query(
        "SELECT lists.*, count(works.id) AS yours, count(listed.other) AS notYours FROM lists " +
            "LEFT JOIN listed ON listed.list = lists.id LEFT JOIN works ON works.id = listed.work AND works.gone = 0 " +
            "GROUP BY lists.id ORDER BY wanted DESC, madeAt"
    )
    fun counted(): Flow<List<CountedList>>

    @Query("SELECT id FROM lists WHERE wanted = 1 LIMIT 1")
    suspend fun wanted(): Long?

    /** The lists that have every one of [works], which are [count]. */
    @Query("SELECT list FROM listed WHERE work IN (:works) GROUP BY list HAVING count(*) = :count")
    fun withWorks(works: List<Long>, count: Int = works.size): Flow<List<Long>>

    @Query("SELECT list FROM listed WHERE other IN (:others) GROUP BY list HAVING count(*) = :count")
    fun withOthers(others: List<Long>, count: Int = others.size): Flow<List<Long>>

    @Query("SELECT elsewhere.* FROM listed JOIN elsewhere ON elsewhere.id = other WHERE list = :list ORDER BY addedAt")
    fun othersOn(list: Long): Flow<List<Other>>

    @Query("DELETE FROM listed WHERE list = :list AND (work IN (:works) OR other IN (:others))")
    suspend fun take(list: Long, works: List<Long>, others: List<Long>)

    @Query("UPDATE lists SET name = :name WHERE id = :list")
    suspend fun rename(list: Long, name: String)

    @Insert
    suspend fun make(list: BookList): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun put(books: List<Listed>)

    @Delete
    suspend fun take(books: List<Listed>)

    @Query("DELETE FROM lists WHERE id = :list AND wanted = 0")
    suspend fun delete(list: Long)
}

data class CountedList(@Embedded val list: BookList, val yours: Int, val notYours: Int)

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
@Suppress("TooManyFunctions") // One for each kind of news that is told anew.
interface Connections {
    @Query("SELECT * FROM connected ORDER BY addedAt")
    fun all(): Flow<List<Connected>>

    @Query("SELECT * FROM connected WHERE id = :id")
    suspend fun one(id: String): Connected?

    @Upsert
    suspend fun put(connected: Connected)

    /**
     * What the reader did in the books of [source] is news again: another account there was never told. Of every book,
     * where it was the way to our own server too.
     */
    @Transaction
    suspend fun tellAnew(source: String) {
        tellPlaces(source)
        tellMarks(source)
        tellSittings(source)
        tellFinished(source)
    }

    /** The same for every book, when a server has come. But not the reading time: the others would count it twice. */
    @Transaction
    suspend fun tellAll() {
        tellPlaces(null)
        tellMarks(null)
        tellFinished(null)
    }

    @Query("UPDATE places SET sent = 0 WHERE device = '${Place.ThisDevice}' AND $InKnown")
    suspend fun tellPlaces(source: String?)

    @Query("UPDATE marks SET sent = 0 WHERE deleted = 0 AND $InBooks")
    suspend fun tellMarks(source: String?)

    /** But for those of a history: they are the business of the app they come from. */
    @Query("UPDATE sittings SET sent = 0 WHERE id NOT LIKE '$OfPast%' AND $InBooks")
    suspend fun tellSittings(source: String)

    /** But for those that only a history has told: they are no news to any server. */
    @Query(
        "UPDATE readings SET finishSaidAt = coalesce(finishSaidAt, finishedAt) " +
            "WHERE finishedAt IS NOT NULL AND $InKnown " +
            "AND NOT EXISTS (SELECT 1 FROM past WHERE past.gaveTo = readings.work AND gaveFinish = readings.finishedAt)"
    )
    suspend fun tellFinished(source: String?)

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

    /** At once: a screen that shows one of them would close if it were gone for a moment. */
    @Transaction
    suspend fun refuseOnly(source: String, files: List<Refused>) {
        forgetRefused(source)
        refuse(files)
    }

    private companion object {
        /** Null stands for all of them. */
        const val InBooks = "(:source IS NULL OR work IN (SELECT work FROM copies WHERE source = :source))"
        const val InKnown = "($InBooks OR EXISTS " +
            "(SELECT 1 FROM exchanged WHERE instr(server, :source || '${Exchanged.Ours} ') = 1))"
    }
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

    @Query("SELECT * FROM answers WHERE question IN (:questions)")
    suspend fun toAll(questions: List<String>): List<Answer>

    @Upsert
    suspend fun put(answer: Answer)

    /** Forgets the answers to every question that begins with [start]. */
    @Query("DELETE FROM answers WHERE substr(question, 1, length(:start)) = :start AND at < :before")
    suspend fun forget(start: String, before: Long)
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
