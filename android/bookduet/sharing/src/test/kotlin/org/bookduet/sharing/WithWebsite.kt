package org.bookduet.sharing

import com.google.common.truth.Truth.assertThat
import kotlin.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import org.bookduet.library.Settings
import org.bookduet.library.history.FoundPast
import org.bookduet.server.SharedBook
import org.bookduet.server.SharedHistory
import org.bookduet.sources.Source
import org.bookduet.sources.SourceKind
import org.bookduet.sources.Sources
import org.bookduet.store.Connected
import org.bookduet.store.Import
import org.bookduet.store.Reading
import org.bookduet.store.Shared
import org.bookduet.testing.suggesting.TestPhone
import org.bookduet.testing.suggesting.found
import org.junit.After

/** A phone and the reader's website. */
abstract class WithWebsite {
    protected val phone = TestPhone()
    internal val website = Website()
    protected val home = MutableStateFlow(listOf("Continue", "Week"))
    protected val connected = MutableStateFlow(emptyList<Connected>())
    protected var plans = 0
    private val database = phone.database

    protected fun sharing(
        scope: CoroutineScope = CoroutineScope(Dispatchers.Unconfined),
        pause: Duration = Duration.ZERO
    ): Sharing {
        val rows = database.shared()
        return Sharing(
            website,
            SharedParts(
                SharedTastes(database.tastes(), database.settings()),
                SharedHistories(database.imports(), phone.histories),
                SharedOpinions(
                    OpinionRows(rows, database.readings(), database.imports(), database.pastBooks(), phone.said)
                ),
                { home },
                rows
            ),
            SharedChanges(Servers(), database.tastes(), database.settings(), database.imports(), rows) { home },
            Settings(database.settings()),
            { plans++ },
            scope
        ).also { it.pause = pause }
    }

    private val sharing by lazy { sharing() }

    @After
    fun close() = database.close()

    /** What was asked for beyond the question whether there is anything new. */
    protected suspend fun share(isDone: Boolean = true): List<String> {
        website.asked.clear()
        assertThat(sharing.sync()).isEqualTo(isDone)
        return website.asked.toList()
    }

    /** What was changed comes to rest, and then nothing is asked for any more. */
    protected suspend fun settle() {
        repeat(3) { val _ = share() }
        assertThat(share()).isEmpty()
    }

    /**
     * The phone is set up from a copy: what it had agreed on is another phone's now. Its imports have other numbers,
     * but that a test has to do itself.
     */
    protected suspend fun fromCopy() = database.copying().shared().forEach {
        database.shared().forget(it.server, it.what)
        database.shared().put(it.copy(what = Shared.copied(it.what)))
    }

    protected suspend fun own(vararg titles: String) =
        database.books().add("s", titles.map { found(it, Website.Author) }, 1)

    protected suspend fun reading(title: String): Reading? = database.readings().of(phone.id(title)).first()

    protected suspend fun bring(vararg books: FoundPast, format: String = "kindle"): Long =
        phone.histories.bring(format, "Kindle.zip", books.toList()).also { phone.histories.use(it) }

    protected suspend fun imports(): List<Import> = database.imports().all().first()

    protected suspend fun titles(import: Long): List<String> =
        phone.histories.known(import).map { it.book.title }.sorted()

    protected fun book(title: String, author: String = "Jane Austen") = FoundPast(title, author, finished = true)

    internal fun there(vararg titles: String, format: String = "kindle") = SharedHistory(
        format,
        "Kindle.zip",
        buys = true,
        books = titles.map {
            SharedBook(it, "Jane Austen", finished = true, opened = true, forChildren = false, counts = true)
        }
    )

    private inner class Servers : Sources {
        override val kinds = emptySet<SourceKind>()
        override val connected: Flow<List<Connected>> = this@WithWebsite.connected
        override suspend fun source(id: String): Source? = null
        override suspend fun connect(kind: String, answers: SourceKind.Answers, change: String?) = error("not asked")
        override suspend fun check(id: String?) = Unit
        override suspend fun remove(id: String) = Unit
    }
}
