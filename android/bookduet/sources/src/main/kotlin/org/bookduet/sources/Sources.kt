package org.bookduet.sources

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import org.bookduet.store.Connected
import org.bookduet.store.Copy

/** The sources the reader has connected. */
interface Sources {
    val kinds: Set<SourceKind>
    val connected: Flow<List<Connected>>

    /** Those that are being asked now what they have. */
    val checking: Flow<Set<String>> get() = flowOf(emptySet())

    fun kind(id: String): SourceKind = kinds.first { it.id == id }

    /** Null once it is removed, or when this version of the app doesn't know its kind. */
    suspend fun source(id: String): Source?

    /** Connects a source, or changes the connection of [change]. Throws the [SourceProblem] to show. */
    suspend fun connect(kind: String, answers: SourceKind.Answers, change: String? = null): Connected

    /** Asks one source, or all of them, what is new. What goes wrong is in [Connected.problem], not thrown. */
    suspend fun check(id: String? = null)

    /** Its books leave the app, except those saved on the phone. */
    suspend fun remove(id: String)
}

/** Where the bytes of [copy] are now: on the phone when it was saved, else where its source says. */
suspend fun Sources.open(copy: Copy): Opened =
    copy.saved?.takeUnless { it.isElsewhere() }?.let(Opened::Here) ?: source(copy.source)?.open(copy)
        ?: throw SourceProblem.NotFound()

/**
 * Whether this belongs to a source on the phone, as a file in one of the reader's own folders does. Only its source
 * knows how to open it. What the app fetched is a path.
 */
internal fun String.isElsewhere() = !startsWith("/")

/**
 * Where the picture at [address] is: the source that wrote the address knows, and says how to be let in. A free library
 * that is turned off knows it too, for the books that stay.
 */
suspend fun Sources.cover(address: String): Opened? =
    (connected.first().map { it.id } + kinds.filter { it.builtIn }.map { it.id }).distinct()
        .firstNotNullOfOrNull { source(it)?.cover(address) }

/** Books on their way to the phone, and those already there. */
interface Saver {
    /** Asks for [copies] to be on the phone. It goes on when the screen is left; how far it is, is in the database. */
    suspend fun save(copies: List<Copy>)

    suspend fun stop(copy: Long)

    /** Takes the file from the phone. The book stays when a server has it. */
    suspend fun remove(copies: List<Copy>)

    /** The file of [copy], fetched now when the phone doesn't have it. It isn't kept unless it is also saved. */
    suspend fun here(copy: Copy): Opened
}
