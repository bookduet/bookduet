package org.bookduet.screen.connect

import com.google.common.truth.Truth.assertThat
import java.lang.reflect.Proxy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.bookduet.screen.connect.ServerSources.View
import org.bookduet.server.Advice
import org.bookduet.server.InfoSource
import org.bookduet.server.InfoSources
import org.bookduet.server.SourceChange
import org.bookduet.server.Told
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ServerSourcesTest {

    private val nothing = Proxy.newProxyInstance(
        Advice::class.java.classLoader,
        arrayOf(Advice::class.java)
    ) { _, _, _ ->
        error("unused")
    } as Advice

    private inner class Server : Advice by nothing {
        override val there = MutableStateFlow(true)
        var on: Boolean? = false
        var takes = CompletableDeferred(true)
        val told = mutableListOf<Pair<String, SourceChange>>()

        override fun sources(): Flow<Told<InfoSources>> = flow {
            on?.let { emit(Told(InfoSources(listOf(source(it))), at = 0, old = false)) }
        }

        override suspend fun change(source: String, change: SourceChange): Boolean {
            told += source to change
            return takes.await()
        }
    }

    private val server = Server()

    private fun source(on: Boolean) = InfoSource("a", "A", InfoSource.Kind.Ratings, on)

    private suspend fun ServerSources.known() = now.first { it is View.Known } as View.Known

    private fun TestScope.sources() = ServerSources(server, backgroundScope)

    @Test
    fun `says when there is no server, and when it doesn't answer`() = runTest {
        val sources = sources()
        server.on = null
        assertThat(sources.now.first { it != View.Asking }).isEqualTo(View.NoAnswer)
        server.there.value = false
        assertThat(sources.now.first { it != View.Asking }).isEqualTo(View.NoServer)
    }

    @Test
    fun `asks again when the reader says so`() = runTest {
        val sources = sources()
        server.on = null
        val seen = mutableListOf<View>()
        backgroundScope.launch { sources.now.collect { seen += it } }
        runCurrent()
        server.on = true
        sources.again()
        runCurrent()
        assertThat(seen).containsExactly(View.Asking, View.NoAnswer, View.Asking, View.Known(listOf(source(true))))
            .inOrder()
    }

    @Test
    fun `a change shows at once, and goes when the server doesn't take it`() = runTest {
        val sources = sources()
        server.takes = CompletableDeferred()
        var taken: Boolean? = null
        launch { taken = sources.change("a", SourceChange(on = true)) }
        runCurrent()
        assertThat(sources.known().all.single().on).isTrue()
        server.takes.complete(false)
        runCurrent()
        assertThat(taken).isFalse()
        assertThat(sources.known().all.single().on).isFalse()
    }

    @Test
    fun `what the server says after a change counts`() = runTest {
        val sources = sources()
        assertThat(sources.change("a", SourceChange(on = true))).isTrue()
        // Asked after it was taken, and changed elsewhere since.
        assertThat(sources.now.first { it is View.Known && !it.all.single().on }).isNotNull()
        assertThat(sources.change("a", SourceChange(token = "x"))).isTrue()
        assertThat(server.told.last()).isEqualTo("a" to SourceChange(token = "x"))
    }

    @Test
    fun `a site asked about lists too stays so when its key changes`() = runTest {
        val sources = sources()
        val seen = mutableListOf<View>()
        backgroundScope.launch { sources.now.collect { seen += it } }
        runCurrent()
        sources.change("a", SourceChange(on = true, lists = true))
        sources.change("a", SourceChange(token = "x"))
        runCurrent()
        val shown = (seen.last() as View.Known).all.single()
        assertThat(shown).isEqualTo(source(true).copy(signedIn = true, lists = true))
    }

    @Test
    fun `two quick changes that aren't taken leave it as it was`() = runTest {
        val sources = sources()
        server.on = true
        val seen = mutableListOf<Boolean>()
        backgroundScope.launch { sources.now.collect { if (it is View.Known) seen += it.all.single().on } }
        runCurrent()
        server.takes = CompletableDeferred()
        listOf(false, true).forEach { on ->
            launch { sources.change("a", SourceChange(on = on)) }
            runCurrent()
        }
        // Each shows at once, but the server is asked for one after the other.
        assertThat(seen).containsExactly(true, false, true).inOrder()
        assertThat(server.told.map { it.second.on }).containsExactly(false)
        server.takes.complete(false)
        runCurrent()
        assertThat(server.told.map { it.second.on }).containsExactly(false, true).inOrder()
        assertThat(sources.known().all.single().on).isTrue()
    }
}
