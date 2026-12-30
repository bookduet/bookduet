package org.bookduet.sharing

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.bookduet.library.ArrangedHome
import org.bookduet.library.AtStart
import org.bookduet.library.Settings
import org.bookduet.library.SourceChoices
import org.bookduet.library.sync.AlsoSynced
import org.bookduet.library.sync.Later
import org.bookduet.server.ReadersTaste
import org.bookduet.server.SharedBooks
import org.bookduet.server.SharedThere
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.Sources
import org.bookduet.store.Imports
import org.bookduet.store.SettingRows
import org.bookduet.store.SharedRows
import org.bookduet.store.Tastes

/** Tells when the reader has changed something that the server is to know. */
@Inject
class SharedChanges(
    private val sources: Sources,
    private val tastes: Tastes,
    private val settings: SettingRows,
    private val imports: Imports,
    private val rows: SharedRows,
    private val home: ArrangedHome
) {
    val all: Flow<List<Any?>> get() = combine(
        sources.connected.map { all -> all.map { it.id } },
        tastes.all(),
        settings.all().map { all -> all.filter { it.name in Words || it.name.endsWith(".stats") } },
        imports.all(),
        rows.histories(),
        rows.opinions(),
        home.parts()
    ) { it.toList() }.distinctUntilChanged()

    private companion object {
        val Words = setOf(ReadersTaste.Words, ReadersTaste.Popular)
    }
}

/** What is shared, each of its own kind. */
@Inject
class SharedParts(
    val tastes: SharedTastes,
    val histories: SharedHistories,
    val opinions: SharedOpinions,
    val home: ArrangedHome,
    val rows: SharedRows
)

/**
 * Keeps the reader's taste, histories and stars the same on the phone and on our server, and tells the server what
 * Home looks like here. The server only keeps things. Whatever changed on both sides is merged on the phone.
 */
@ContributesIntoSet(AppScope::class, binding = binding<AtStart>())
@ContributesIntoSet(AppScope::class, binding = binding<AlsoSynced>())
@SingleIn(AppScope::class)
@Inject
class Sharing(
    private val there: SharedThere,
    private val parts: SharedParts,
    private val changes: SharedChanges,
    private val settings: Settings,
    private val later: Later,
    private val scope: CoroutineScope
) : AtStart, AlsoSynced {
    private val one = Mutex()

    /** The reader ticks one thing after the other. */
    internal var pause = 5.seconds

    /** Once the app has come to the front, [sync] is asked for anyway. */
    @OptIn(FlowPreview::class)
    override fun start() {
        scope.launch { changes.all.drop(1).debounce(pause).collect { if (!sync()) later.plan() } }
    }

    override suspend fun sync(): Boolean = one.withLock {
        try {
            val found = there.find()?.takeIf { settings.of(SourceChoices(it.source).stats).first() }
            found == null || share(found.books)
        } catch (_: SourceProblem) {
            false
        }
    }

    private suspend fun share(books: SharedBooks): Boolean {
        val now = try {
            books.now()
        } catch (_: SourceProblem.NotFound) {
            // An older server, which keeps none of this.
            return true
        }
        val ledger = Ledger(now.id, parts.rows)
        return listOf<suspend () -> Boolean>(
            { parts.tastes.share(now.taste, books, ledger).let { true } },
            { parts.histories.share(now, books, ledger) },
            // The histories have stars too.
            { parts.opinions.share(books.now().opinions, books, ledger).let { true } },
            { arranged(books, ledger).let { true } }
        ).map { part -> unlessBroken(part) }.all { it }
    }

    /**
     * What the server can't take now it can't take a minute later either, and the rest is to go on. What isn't there
     * any more went in this very moment.
     */
    private suspend fun unlessBroken(part: suspend () -> Boolean): Boolean = try {
        part()
    } catch (_: SourceProblem.Broken) {
        true
    } catch (_: SourceProblem.NotFound) {
        false
    }

    private suspend fun arranged(books: SharedBooks, ledger: Ledger) {
        val home = parts.home.parts().first()
        if (home == ledger.of<List<String>>(Home)) return
        books.arranged(home)
        ledger.note(Home, home)
    }

    private companion object {
        const val Home = "home"
    }
}
