package org.bookduet.screen.settings

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import org.bookduet.server.About
import org.bookduet.server.Advice
import org.bookduet.server.AuthorBooks
import org.bookduet.server.Authors
import org.bookduet.server.BestAsked
import org.bookduet.server.BookList
import org.bookduet.server.BookLists
import org.bookduet.server.BookName
import org.bookduet.server.Found
import org.bookduet.server.InfoSources
import org.bookduet.server.KnownBook
import org.bookduet.server.Matches
import org.bookduet.server.Offers
import org.bookduet.server.OffersAsked
import org.bookduet.server.ScoreDetails
import org.bookduet.server.Scores
import org.bookduet.server.SeriesBooks
import org.bookduet.server.Sites
import org.bookduet.server.SourceChange
import org.bookduet.server.Suggestions
import org.bookduet.server.SuggestionsAsked
import org.bookduet.server.Told
import org.bookduet.sources.Source
import org.bookduet.sources.SourceKind
import org.bookduet.sources.Sources
import org.bookduet.store.Connected
import org.bookduet.store.DuetDatabase
import org.robolectric.Shadows.shadowOf

internal fun newDatabase(): DuetDatabase = Room.inMemoryDatabaseBuilder(
    ApplicationProvider.getApplicationContext<Context>(),
    DuetDatabase::class.java
).build()

/** Five past nine in the evening of 24 December 2026, until it is moved. */
internal class MovedClock(
    var at: Instant = Instant.parse("2026-12-24T21:05:00Z"),
    var place: ZoneId = ZoneId.of("Europe/London")
) : Clock() {
    override fun instant(): Instant = at

    override fun getZone(): ZoneId = place

    override fun withZone(zone: ZoneId): Clock = this
}

/** A server that says what a test puts here; [reachable] false gives only old answers, as [Advice] does. */
internal class ToldAdvice : Advice {
    override val there = MutableStateFlow(true)
    var reachable = true
    val series = mutableMapOf<String, List<KnownBook>>()
    val authors = mutableMapOf<String, List<KnownBook>>()

    /** Titles that can be bought as audiobooks. */
    val sold = mutableSetOf<String>()

    private fun <T> told(what: T): Flow<Told<T>> = flowOf(Told(what, 0, old = !reachable))

    override fun series(name: String, author: String) =
        series[name]?.let { told(SeriesBooks(name, author, it)) } ?: emptyFlow()

    override fun author(name: String) = authors[name]?.let { told(AuthorBooks(name, it)) } ?: emptyFlow()

    override suspend fun match(books: List<BookName>): Matches? = if (!reachable) {
        null
    } else {
        Matches(
            books.map { Matches.Match(KnownBook(it.title, it.title, it.author, audio = it.title in sold), sure = true) }
        )
    }

    override fun scores(books: List<BookName>): Flow<Told<Scores>> = emptyFlow()

    override fun score(book: BookName): Flow<Told<ScoreDetails>> = emptyFlow()
    override suspend fun scoresNow(books: List<BookName>, look: Boolean): Scores? = null
    override suspend fun sites(book: BookName, again: Boolean): Sites? = null

    override fun about(book: BookName): Flow<Told<About>> = emptyFlow()

    override fun search(text: String, country: String, languages: List<String>): Flow<Told<Found>> = emptyFlow()

    override fun best(ask: BestAsked): Flow<Told<BookList>> = emptyFlow()

    override fun authors(genre: String?): Flow<Told<Authors>> = emptyFlow()

    override fun bestsellers(country: String): Flow<Told<BookLists>> = emptyFlow()

    override fun offers(ask: OffersAsked): Flow<Told<Offers>> = emptyFlow()

    override fun suggestions(ask: SuggestionsAsked): Flow<Told<Suggestions>> = emptyFlow()

    override fun sources(): Flow<Told<InfoSources>> = emptyFlow()

    override suspend fun change(source: String, change: SourceChange) = false
}

/** An app with kinds of sources of these names. */
internal class OnlyKinds(vararg names: String) : Sources {
    override val kinds: Set<SourceKind> = names.map(::Kind).toSet()
    override val connected: Flow<List<Connected>> = emptyFlow()

    override suspend fun source(id: String): Source? = null

    override suspend fun connect(kind: String, answers: SourceKind.Answers, change: String?) = error("Not asked")

    override suspend fun check(id: String?) = Unit

    override suspend fun remove(id: String) = Unit

    private class Kind(override val id: String) : SourceKind {
        override val shown = SourceKind.Shown(0, 0, 0)
        override val signIn = null

        override suspend fun connect(answers: SourceKind.Answers) = error("Not asked")

        override fun open(connected: Connected, secrets: Map<String, String>) = error("Not asked")
    }
}

/** This module alone has no screen that a notification could open. */
internal fun launchable(app: Application) = object : ContextWrapper(app) {
    override fun getPackageManager(): PackageManager = app.packageManager.also {
        shadowOf(it).addActivityIfNotPresent(ComponentName(packageName, "Main"))
        shadowOf(it).addIntentFilterForActivity(
            ComponentName(packageName, "Main"),
            IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
        )
    }
}
