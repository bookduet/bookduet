@file:Suppress("MagicNumber") // The numbers of the drawings.

package org.bookduet.app.world

import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import mockwebserver3.MockResponse
import okio.Buffer
import org.bookduet.app.World
import org.bookduet.sources.Catalogue
import org.bookduet.sources.Opened
import org.bookduet.sources.Source
import org.bookduet.sources.SourceKind
import org.bookduet.sources.SourceProblem
import org.bookduet.store.Connected
import org.bookduet.store.Copy
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.testing.sample
import org.bookduet.ui.R as UiR

private const val Alice = "Alice in Wonderland"
private const val Carroll = "Lewis Carroll"

/** Four free libraries that are on, as the drawings have them, with the books they show and what they cost to fetch. */
val FreeLibraries = World.Part {
    kinds += FreeKind
    library(
        "Standard Ebooks",
        listOf(
            text(Alice, Carroll, edition = "Best typesetting"),
            text("Dracula", "Bram Stoker"),
            text("Emma", "Jane Austen")
        )
    )
    library("Project Gutenberg", listOf(text(Alice, Carroll)))
    library("Wikisource", listOf(text("Белые ночи", "Фёдор Достоевский", "ru")))
    val readings = List(6) { read(Alice, Carroll, "Reader ${it + 1}", 180 + it) }
    library(
        "LibriVox",
        readings + read("Sherlock Holmes", "Arthur Conan Doyle", "Reader 7", 640) +
            read("Детство", "Лев Толстой", "Reader 8", 300, "ru")
    )
    answer("GET /free/", "a book")
    network.add(0) { request ->
        MockResponse.Builder().body(Buffer().write(sample("alice.epub"))).build()
            .takeIf { request.target.startsWith("/free/") && request.target.endsWith("epub") }
    }
}

/** The free libraries don't answer. */
val FreeLibrariesSilent = World.Part { sources.values.filterIsInstance<Library>().forEach { it.silent = true } }

private suspend fun World.library(name: String, books: List<FoundBook>) {
    val id = name.lowercase().replace(' ', '-')
    sources[id] = Library(this, books)
    database.connections().put(Connected(id, FreeKind.id, name, addedAt = day(1)))
}

private fun text(title: String, author: String, language: String = "en", edition: String? = null) = FoundBook(
    "$title $edition",
    title,
    author,
    listOf(FoundFile("epub", 200_000, edition = edition)),
    language = language,
    authorDied = 1898
)

private fun read(title: String, author: String, narrator: String, minutes: Int, language: String = "en") = FoundBook(
    "$title $narrator",
    title,
    author,
    listOf(FoundFile("mp3", 90_000_000, narrator, minutes)),
    language = language,
    minutes = minutes
)

private class Library(private val world: World, private val all: List<FoundBook>) : Source, Catalogue {
    var silent = false

    override val catalogue get() = this

    override fun books(): Flow<List<FoundBook>> = emptyFlow()

    override suspend fun open(copy: Copy) = Opened.There(world.server.url("/free/${copy.id}.${copy.format}"))

    override suspend fun find(text: String, language: String?, audio: Boolean?, limit: Int): List<FoundBook> {
        if (silent || world.offline) throw SourceProblem.Unreachable("free.example", null)
        val words = text.lowercase(Locale.ROOT)
        return all.filter {
            (language == null || it.language == language) && (audio == null || audio == (it.minutes != null)) &&
                (words in it.title.lowercase(Locale.ROOT) || words in it.author.lowercase(Locale.ROOT))
        }.take(limit)
    }
}

/** Needs no login, as every free library. */
private object FreeKind : SourceKind {
    override val id = "free-library-of-tests"
    override val shown =
        SourceKind.Shown(UiR.string.undo, UiR.string.undo, UiR.drawable.ic_library, SourceKind.Group.Free)
    override val signIn = null

    override suspend fun connect(answers: SourceKind.Answers) = SourceKind.Connection("Free library", null, null)

    override fun open(connected: Connected, secrets: Map<String, String>): Source =
        throw SourceProblem.Broken("the world opens these")
}
