package org.bookduet.screen.stats

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import org.bookduet.library.ReadingTime
import org.bookduet.library.Settings
import org.bookduet.store.DuetDatabase
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.store.PlaceKind
import org.bookduet.store.Sitting

/** The area's own classes on a database in memory. It is Thursday 24 December 2026, 21:05 in London. */
internal class WithDatabase(asked: (String) -> Unit = {}) {
    val database = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        DuetDatabase::class.java
    ).setQueryCallback({ question, _ -> asked(question) }, Runnable::run).build()
    var zone: ZoneId = ZoneId.of("Europe/London")
    var now = LocalDateTime.parse("2026-12-24T21:05")
    val clock = object : Clock() {
        override fun getZone(): ZoneId = this@WithDatabase.zone
        override fun withZone(zone: ZoneId): Clock = this
        override fun instant(): Instant = now.atZone(this@WithDatabase.zone).toInstant()
    }
    val settings = Settings(database.settings())
    val time = ReadingTime(database.stats(), settings, clock)
    val stats = ReadingStats(
        database.stats(),
        time,
        settings,
        database.books(),
        database.readings(),
        database.sittings(),
        clock
    )
    val finished = FinishedBooks(database.stats(), database.readings(), database.places(), clock)
    val notes = Notes(database.stats(), clock)

    suspend fun add(vararg titles: String) = database.books().add(
        "s",
        titles.map { FoundBook(it, it, "Author", listOf(FoundFile("epub"))) },
        1
    )

    suspend fun sat(start: String, minutes: Int, work: Long = 1, kind: PlaceKind = PlaceKind.Text) {
        val at = LocalDateTime.parse(start).atZone(zone)
        val millis = at.toInstant().toEpochMilli()
        database.sittings().put(
            Sitting(
                "$start $work $kind",
                work,
                kind,
                millis,
                millis + minutes * 60_000,
                minutes * 60_000L,
                utcOffset = at.offset.totalSeconds * 1_000
            )
        )
    }
}
