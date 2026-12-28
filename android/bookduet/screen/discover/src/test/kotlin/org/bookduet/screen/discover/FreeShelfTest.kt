package org.bookduet.screen.discover

import com.google.common.truth.Truth.assertThat
import java.time.Duration
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.bookduet.ratings.AskedBy
import org.bookduet.server.ScoreOf
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FreeShelfTest {

    private val phone = TestPhone()

    init {
        phone.library.books = listOf(found("Alice", "Carroll"), found("Emma", "Austen"))
    }

    @After
    fun close() = phone.database.close()

    private suspend fun loved() = phone.free.find("", emptyList(), null).last()

    @Test
    fun `free books have the scores the server knows, and do without`() = runTest {
        phone.server.scores = mapOf("Emma" to ScoreOf("k", 4.2, 900))
        assertThat(loved().books.map { it.score }).containsExactly(null, 4.2).inOrder()
        phone.server.silent = true
        assertThat(phone.free.find("Emma", emptyList(), null).last().books).hasSize(1)
    }

    @Test
    fun `ratings show as sites answer, and are there at once the next time`() = runTest {
        phone.ratings.by.value = AskedBy.Phone
        val emma = ScoreOf("", 4.2, 900)
        phone.ratings.answers += listOf(emptyMap(), mapOf("Emma" to emma), mapOf("Emma" to emma, "Alice" to emma))
        val seen = phone.free.find("", emptyList(), null).toList().map { found -> found.books.map { it.score } }
        assertThat(seen.distinct().drop(1))
            .containsExactly(listOf(null, null), listOf(null, 4.2), listOf(4.2, 4.2)).inOrder()
        assertThat(phone.free.find("", emptyList(), null).first().books.map { it.score }).containsExactly(4.2, 4.2)
    }

    @Test
    fun `a phone asks about more books only when more are wanted, a server about all`() = runTest {
        phone.library.books = List(100) { found("Sea $it", "Author $it") }
        phone.ratings.by.value = AskedBy.Phone
        val _ = phone.free.all(emptyList(), null, null)
        assertThat(phone.ratings.asked).isEmpty()
        val _ = phone.free.find("Sea", emptyList(), null, limit = 60).last()
        assertThat(phone.ratings.asked.single()).hasSize(60)
        phone.ratings.by.value = AskedBy.Server
        val _ = phone.free.all(emptyList(), null, null)
        assertThat(phone.ratings.asked.last()).hasSize(100)
    }

    @Test
    fun `a rating that no site gives any more goes`() = runTest {
        phone.server.scores = mapOf("Emma" to ScoreOf("k", 4.2, 900))
        val _ = loved()
        phone.server.scores = emptyMap()
        assertThat(loved().books.map { it.score }).containsExactly(null, null)
        assertThat(phone.free.find("", emptyList(), null).first().books.map { it.score }).containsExactly(null, null)
    }

    @Test
    fun `a rating from before stays while sites haven't answered yet`() = runTest {
        phone.server.scores = mapOf("Emma" to ScoreOf("k", 4.2, 900))
        val _ = loved()
        phone.ratings.answers += listOf(emptyMap(), emptyMap())
        phone.server.scores = emptyMap()
        val first = phone.free.find("", emptyList(), null).toList().dropLast(1)
        assertThat(first.map { it.books.last().score }.distinct()).containsExactly(4.2)
    }

    @Test
    fun `ratings that come while more is asked for show with the books that were there`() = runTest {
        phone.library.books = List(70) { found("Sea $it", "Author $it") }
        val asked = MutableStateFlow(FreeAsk("Sea"))
        val seen = mutableListOf<FreeFound>()
        backgroundScope.launch { phone.free.search(asked).collect { seen += it } }
        while (seen.lastOrNull()?.books?.size != 30) delay(1)
        phone.server.scores = mapOf("Sea 0" to ScoreOf("k", 4.2, 900))
        asked.value = FreeAsk("Sea", limit = 60)
        while (seen.last().books.firstOrNull()?.score != 4.2) delay(1)
        assertThat(seen.last().books.size).isGreaterThan(30)
        // Nor do they go while the next ones are looked for, or when nobody answers about those.
        seen.clear()
        phone.server.silent = true
        asked.value = FreeAsk("Sea", limit = 90)
        while (seen.lastOrNull()?.books?.size != 70) delay(1)
        assertThat(seen.all { it.books.first().score == 4.2 }).isTrue()
    }

    @Test
    fun `who wants no ratings any more sees none from before`() = runTest {
        phone.server.scores = mapOf("Emma" to ScoreOf("k", 4.2, 900))
        val _ = loved()
        phone.ratings.by.value = AskedBy.Nobody
        assertThat(loved().books.map { it.score }).containsExactly(null, null)
    }

    @Test
    fun `what others love is still there when no library answers, with its age`() = runTest {
        val at = phone.clock.millis()
        loved()
        phone.clock.pass(Duration.ofDays(2))
        phone.library.books = null
        val found = loved()
        assertThat(found.books).hasSize(2)
        assertThat(found.failed to found.since).isEqualTo(true to at)
        assertThat(phone.free.find("Alice", emptyList(), null).last().books).isEmpty()
    }

    @Test
    fun `books without an author that share their title are there once`() = runTest {
        phone.library.books = listOf("1", "2").map { found("Poems", "").copy(key = it) }
        assertThat(phone.free.find("Poems", emptyList(), null).last().books).hasSize(1)
    }

    @Test
    fun `more of what was searched comes after what is there`() = runTest {
        phone.library.books = List(70) { found("Sea $it", "Author $it") }
        val asked = MutableStateFlow(FreeAsk("Sea"))
        val seen = mutableListOf<FreeFound>()
        backgroundScope.launch { phone.free.search(asked).collect { seen += it } }
        suspend fun until(fits: (FreeFound) -> Boolean) {
            while (seen.lastOrNull()?.let { !it.busy && fits(it) } != true) delay(1)
        }
        until { it.books.size == 30 }
        val first = seen.last().books
        seen.clear()
        // Another library was quicker this time.
        phone.library.books = phone.library.books!!.reversed()
        asked.value = FreeAsk("Sea", limit = 60)
        until { it.books.size > 30 }
        assertThat(seen.all { it.books.take(30) == first }).isTrue()
        asked.value = FreeAsk("Emma")
        until { it.books.isEmpty() }
    }

    @Test
    fun `a search that found nothing is tried again once a day, until it is there`() = runTest {
        val later = phone.later(backgroundScope)
        later.remember("Dune")
        phone.server.found = listOf(known("Dune"))
        later.ask()
        assertThat(later.wishes.first().single().found).isFalse()
        phone.clock.pass(Duration.ofDays(1))
        later.ask()
        assertThat(later.wishes.first().single().found).isTrue()
    }

    @Test
    fun `when nobody can be asked, the search waits for the next start`() = runTest {
        val later = phone.later(backgroundScope)
        later.remember("Dune")
        val asked = later.wishes.first()
        phone.clock.pass(Duration.ofDays(1))
        phone.server.silent = true
        phone.library.books = null
        later.ask()
        assertThat(later.wishes.first()).isEqualTo(asked)
    }
}
