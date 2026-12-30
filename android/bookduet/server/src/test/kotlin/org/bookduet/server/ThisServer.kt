package org.bookduet.server

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import mockwebserver3.MockWebServer
import okhttp3.Headers.Companion.headersOf
import org.bookduet.sources.KeyLogin
import org.bookduet.sources.Opened
import org.bookduet.sources.Source
import org.bookduet.sources.SourceKind
import org.bookduet.sources.Sources
import org.bookduet.store.Connected
import org.bookduet.store.Copy
import org.bookduet.store.FoundBook

/** A folder of files, and our own [server] under the name "1", unless it is another kind. */
internal class ThisServer(private val server: MockWebServer, private val isOurs: () -> Boolean = { true }) : Sources {
    override val kinds = emptySet<SourceKind>()
    override val connected: Flow<List<Connected>> = flow {
        emit(listOf(Connected("0", "k", "Folder", addedAt = 1), Connected("1", "k", "Home", addedAt = 1)))
    }

    override suspend fun source(id: String): Source = if (id == "1" && isOurs()) Ours() else Folder()

    override suspend fun connect(kind: String, answers: SourceKind.Answers, change: String?) = error("unused")
    override suspend fun check(id: String?) = Unit
    override suspend fun remove(id: String) = Unit

    private open class Folder : Source {
        override fun books(): Flow<List<FoundBook>> = flowOf(emptyList())
        override suspend fun open(copy: Copy): Opened = error("unused")
    }

    private inner class Ours :
        Folder(),
        HasAdvice {
        override val login = KeyLogin.bearer("x")

        override suspend fun advice() = server.url("/api/v1/bookduet") to headersOf()
    }
}
