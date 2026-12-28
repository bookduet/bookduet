package org.bookduet.screen.connect

import com.google.common.truth.Truth.assertThat
import java.lang.reflect.Proxy
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.bookduet.server.Advice
import org.bookduet.server.Library
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class WholeLibraryTest {

    private val nothing = Proxy.newProxyInstance(
        Advice::class.java.classLoader,
        arrayOf(Advice::class.java)
    ) { _, _, _ ->
        error("unused")
    } as Advice

    private inner class Server : Advice by nothing {
        override val there = MutableStateFlow(true)
        var says: Library? = Library(on = true, done = 40, all = 100, daysLeft = 1)
        var takes = CompletableDeferred(true)
        val told = mutableListOf<Boolean>()

        override suspend fun library() = says

        override suspend fun rateLibrary(on: Boolean): Boolean {
            told += on
            return takes.await().also { if (it) says = says?.copy(on = on) }
        }
    }

    private val server = Server()
    private val seen = mutableListOf<Library?>()

    private fun TestScope.library() = WholeLibrary(server, backgroundScope).also { library ->
        backgroundScope.launch { library.now.collect { seen += it } }
        runCurrent()
    }

    @Test
    fun `says how far the server is, and looks again now and then`() = runTest {
        library()
        assertThat(seen.last()?.done).isEqualTo(40)
        server.says = Library(on = true, done = 60, all = 100, daysLeft = 1)
        advanceTimeBy(31.seconds)
        assertThat(seen.last()?.done).isEqualTo(60)
        // Away for a moment: what it said last stays.
        server.says = null
        advanceTimeBy(31.seconds)
        assertThat(seen.last()?.done).isEqualTo(60)
    }

    @Test
    fun `nothing is said without a server, or by one that is somebody else's`() = runTest {
        library()
        assertThat(seen.last()).isNotNull()
        server.there.value = false
        runCurrent()
        assertThat(seen.last()).isNull()
        seen.clear()
        server.says = null
        server.there.value = true
        runCurrent()
        assertThat(seen.filterNotNull()).isEmpty()
    }

    @Test
    fun `a choice shows at once, and goes when the server doesn't take it`() = runTest {
        val library = library()
        server.takes = CompletableDeferred()
        var taken: Boolean? = null
        launch { taken = library.rate(false) }
        runCurrent()
        assertThat(seen.last()?.on).isFalse()
        server.takes.complete(false)
        runCurrent()
        assertThat(taken).isFalse()
        assertThat(seen.last()?.on).isTrue()
    }

    @Test
    fun `the server has the last choice, and what it says later counts`() = runTest {
        val library = library()
        server.takes = CompletableDeferred()
        // Whoever leaves the screen meanwhile has still chosen.
        val screen = launch { library.rate(false) }
        runCurrent()
        launch { library.rate(true) }
        runCurrent()
        screen.cancel()
        assertThat(server.told).containsExactly(false)
        server.takes.complete(true)
        runCurrent()
        assertThat(server.told).containsExactly(false, true).inOrder()
        assertThat(seen.last()?.on).isTrue()
        // Turned off on another phone.
        server.says = server.says?.copy(on = false)
        advanceTimeBy(31.seconds)
        assertThat(seen.last()?.on).isFalse()
    }
}
