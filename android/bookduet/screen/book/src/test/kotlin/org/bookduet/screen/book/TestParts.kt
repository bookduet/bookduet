package org.bookduet.screen.book

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.lang.reflect.Proxy
import java.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.emptyFlow
import org.bookduet.library.BroughtFiles
import org.bookduet.library.Country
import org.bookduet.library.FreeBooks
import org.bookduet.library.NextReads
import org.bookduet.library.OwnLists
import org.bookduet.library.Progress
import org.bookduet.library.RoomShelf
import org.bookduet.library.Settings
import org.bookduet.library.history.Histories
import org.bookduet.library.history.SaidOfOthers
import org.bookduet.library.sync.SyncParts
import org.bookduet.library.sync.Syncing
import org.bookduet.ratings.KeptScores
import org.bookduet.ratings.Ratings
import org.bookduet.shops.Shops
import org.bookduet.sources.ServerClocks
import org.bookduet.store.DuetDatabase
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.store.Tastes

/** A server and sources that say nothing. */
internal inline fun <reified T : Any> silent(): T =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, _, _ -> emptyFlow<Any>() } as T

/** What the screens of a book are made of, on a phone without a source. */
internal class TestParts(ratings: Ratings = silent(), tastes: (Tastes) -> Tastes = { it }) {
    val database = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        DuetDatabase::class.java
    ).build()
    private val scope = CoroutineScope(SupervisorJob())
    private val clock = Clock.systemUTC()
    private val settings = Settings(database.settings())
    val parts = BookParts(
        RoomShelf(database.books(), database.readings()),
        silent(),
        database.places(),
        database.sittings(),
        database.savings(),
        silent(),
        clock,
        silent()
    )

    private val free = FreeBooks(silent(), database.books(), clock)
    private val country = Country(settings, ApplicationProvider.getApplicationContext())

    private fun syncing() = Syncing(
        SyncParts(
            silent(),
            silent(),
            ServerClocks(),
            silent(),
            database.books(),
            database.nexts(),
            database.answers(),
            database.exchanges()
        ),
        Progress(database.books(), database.readings(), database.places(), database.sittings(), clock),
        settings,
        {},
        emptySet(),
        clock,
        scope
    )

    val more = BookAdvice(
        silent(),
        NextReads(database.nexts(), tastes(database.tastes())),
        silent(),
        KeptScores(ratings, database.books(), clock, scope),
        ratings,
        emptySet(),
        syncing(),
        country,
        Shops(silent(), country),
        free
    )

    val elsewhere = ElsewhereParts(
        database.others(),
        OwnLists(database.lists(), clock),
        SaidOfOthers(
            database.imports(),
            database.pastBooks(),
            Histories(
                emptySet(),
                database.imports(),
                database.pastBooks(),
                database.copying(),
                ApplicationProvider.getApplicationContext(),
                clock
            ),
            clock
        ),
        free,
        BroughtFiles(
            ApplicationProvider.getApplicationContext(),
            silent(),
            database.books(),
            database.connections(),
            scope
        )
    )

    /** A book of the reader's. */
    suspend fun emma(): Long {
        database.books().add("s", listOf(FoundBook("1", "Emma", "Jane Austen", listOf(FoundFile("epub")))), now = 1)
        return database.books().search("Emma").single().id
    }

    fun close() {
        scope.cancel()
        database.close()
    }
}
