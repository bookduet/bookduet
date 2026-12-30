package org.bookduet.app

import com.google.common.truth.Truth.assertThat
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.bookduet.library.Settings
import org.bookduet.library.history.FoundPast
import org.bookduet.library.history.FoundSitting
import org.bookduet.server.HttpShared
import org.bookduet.sharing.OpinionRows
import org.bookduet.sharing.SharedChanges
import org.bookduet.sharing.SharedHistories
import org.bookduet.sharing.SharedOpinions
import org.bookduet.sharing.SharedParts
import org.bookduet.sharing.SharedTastes
import org.bookduet.sharing.Sharing
import org.bookduet.source.bookorbit.BookorbitKind
import org.bookduet.sources.Signing
import org.bookduet.sources.Source
import org.bookduet.sources.SourceKind.Answers
import org.bookduet.sources.SourceKind.Way
import org.bookduet.sources.Sources
import org.bookduet.store.Connected
import org.bookduet.store.Other
import org.bookduet.store.Reading
import org.bookduet.store.Taste
import org.bookduet.store.TasteKind
import org.bookduet.testing.KindTest.MemorySecrets
import org.bookduet.testing.suggesting.TestPhone
import org.junit.Assume.assumeNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Two phones of one reader on a real server, as in [LiveSyncTest]. What one of them knows comes to the other. */
@RunWith(RobolectricTestRunner::class)
class LiveSharingTest {
    private class Phone(private val home: List<String>) :
        TestPhone(),
        Sources {
        private val http = OkHttpClient.Builder().addInterceptor(Signing()).build()
        private val secrets = MemorySecrets()
        private val kind = BookorbitKind(http, database.connections(), secrets)
        private lateinit var source: Source
        val titles = mutableListOf<String>()
        private val rows = database.shared()
        private val sharing = Sharing(
            HttpShared(this, http),
            SharedParts(
                SharedTastes(database.tastes(), database.settings()),
                SharedHistories(database.imports(), histories),
                SharedOpinions(OpinionRows(rows, database.readings(), database.imports(), database.pastBooks(), said)),
                { flowOf(home) },
                rows
            ),
            SharedChanges(this, database.tastes(), database.settings(), database.imports(), rows) {
                flowOf(home)
            },
            Settings(database.settings()),
            {},
            CoroutineScope(Dispatchers.Default)
        )

        override val kinds = setOf(kind)
        override val connected = database.connections().all()
        override suspend fun source(id: String) = source
        override suspend fun connect(kind: String, answers: Answers, change: String?) = error("not asked")
        override suspend fun check(id: String?) = Unit
        override suspend fun remove(id: String) = Unit

        suspend fun signIn(address: String) {
            val (user, password) = System.getenv("LIVE_USER") to System.getenv("LIVE_PASSWORD")
            val connection = kind.connect(Answers(Way.Password, address, user = user, password = password))
            secrets.keep("live", connection.secrets)
            val connected =
                with(connection) { Connected("live", kind.id, name, this.address, user, options, addedAt = 1) }
            database.connections().put(connected)
            source = kind.open(connected, connection.secrets)
            source.books().collect { found ->
                titles += found.map { it.title }
                database.books().add("live", found, now = 1)
            }
        }

        suspend fun share() = assertThat(sharing.sync()).isTrue()

        suspend fun reading(title: String) = database.readings().of(id(title)).first()

        suspend fun rate(title: String, stars: Int?, isOut: Boolean = false) =
            database.readings().put((reading(title) ?: Reading(id(title))).copy(stars = stars, notMyTaste = isOut))

        suspend fun imports() = database.imports().all().first().associate { it.format to it.id }

        suspend fun tastes() = database.tastes().all().first().map { Triple(it.kind, it.name, it.liked) }

    }

    @Test
    fun `what one phone knows of the reader comes to the other`() = runBlocking<Unit> {
        val address = System.getenv("LIVE_BOOKORBIT")
        assumeNotNull(address)
        val phone = Phone(listOf("Continue", "Week"))
        val tablet = Phone(listOf("Week"))
        listOf(phone, tablet).forEach { it.signIn(address!!) }
        val (first, second) = phone.titles.distinct()

        val read = FoundPast(
            "Obscure Matter",
            "Nobody Known",
            startedOn = LocalDate.of(2025, 5, 1),
            finishedOn = LocalDate.of(2025, 5, 3),
            finished = true,
            opened = true,
            stars = 4.5,
            series = "Matters",
            minutes = 60,
            genres = listOf("Fantasy"),
            sittings = listOf(FoundSitting(1_746_100_000_000, 1_746_103_600_000, 3_000_000))
        )
        val brought = phone.histories.bring("kindle", "Kindle.zip", listOf(read, read.copy(title = "Dim Matter")))
        phone.histories.use(brought)
        phone.database.tastes().put(Taste(0, TasteKind.Genre, "Fantasy", liked = true))
        phone.database.tastes().put(Taste(0, TasteKind.Author, "Roger Zelazny", liked = false))
        phone.rate(first, 5)
        phone.rate(second, null, isOut = true)
        repeat(2) { phone.share() }

        repeat(2) { tablet.share() }
        val there = tablet.imports().getValue("kindle")
        assertThat(tablet.histories.known(there)).containsExactlyElementsIn(phone.histories.known(brought))
        assertThat(tablet.tastes()).containsAtLeastElementsIn(phone.tastes())
        assertThat(tablet.reading(first)?.stars).isEqualTo(5)
        assertThat(tablet.reading(second)?.notMyTaste).isTrue()

        // And back, with everything taken back.
        tablet.rate(first, 2)
        tablet.rate(second, null)
        tablet.database.tastes().delete(TasteKind.Genre, "Fantasy")
        val _ = tablet.said.rate(Other(key = "", title = "Dim Matter", author = "Nobody Known"), 3)
        tablet.histories.remove(there)
        repeat(2) { tablet.share() }
        repeat(2) { phone.share() }
        assertThat(phone.reading(first)?.stars).isEqualTo(2)
        assertThat(phone.reading(second)?.notMyTaste).isFalse()
        assertThat(phone.tastes().map { it.second }).doesNotContain("Fantasy")
        assertThat(phone.imports().keys).contains("said")
        assertThat(phone.imports().keys).doesNotContain("kindle")

        // The server is as it was, but for the book that was told of.
        listOf(first, second).forEach { phone.rate(it, null) }
        phone.database.tastes().delete(TasteKind.Author, "Roger Zelazny")
        phone.share()
        listOf(phone, tablet).forEach { it.database.close() }
    }
}
