@file:Suppress("MagicNumber") // The numbers of the drawings.

package org.bookduet.app.world

import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import mockwebserver3.MockResponse
import okio.Buffer
import org.bookduet.app.World
import org.bookduet.sources.Catalogue
import org.bookduet.sources.Genre
import org.bookduet.sources.Opened
import org.bookduet.sources.Source
import org.bookduet.sources.SourceProblem
import org.bookduet.store.Copy
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.testing.sample

private const val Alice = "Alice in Wonderland"
private const val Carroll = "Lewis Carroll"

/** The four free libraries that are on from the start answer, with the books the drawings show and what those cost. */
val FreeLibraries = World.Part {
    library(
        "standardebooks",
        listOf(
            text(Alice, Carroll, edition = "Best typesetting"),
            text("Dracula", "Bram Stoker"),
            text("Emma", "Jane Austen")
        )
    )
    library("gutenberg", listOf(text(Alice, Carroll)))
    library("wikisource", listOf(text("Белые ночи", "Фёдор Достоевский", "ru")))
    val readings = List(6) { read(Alice, Carroll, "Reader ${it + 1}", 180 + it) }
    library(
        "librivox",
        readings + read("Sherlock Holmes", "Arthur Conan Doyle", "Reader 7", 640) +
            read("Детство", "Лев Толстой", "Reader 8", 300, "ru")
    )
    answer("GET /free/", "a book")
    network.add(0) { request ->
        MockResponse.Builder().body(Buffer().write(sample("alice.epub"))).build()
            .takeIf { request.target.startsWith("/free/") && request.target.endsWith("epub") }
    }
}

/** Two books without an author that share their title, both among the reader's own and in a free library. */
val TwoOfOneName = World.Part {
    val two = List(2) { text("Poems", "").copy(key = "poems $it") }
    library("gutenberg", two)
    database.books().add(Phone.Id, two.map { it.copy(pages = 90) }, day(3))
}

/** More free books of one name than are asked for at a time. */
val ManyFree = World.Part { library("gutenberg", List(70) { text("Long story ${it + 1}.", "Someone") }) }

/** Free books of a genre. Of two of them our server knows what readers think. */
val FreeFantasy = World.Part {
    val names = listOf("Known to nobody", "Loved by a few", "Loved by all")
    library("gutenberg", names.map { text(it, "Someone").copy(genres = listOf("Fantasy")) })
    library("standardebooks", listOf(text("Fantasy of another kind", "Someone")))
}

/** The free libraries don't answer. */
val FreeLibrariesSilent = World.Part { sources.values.filterIsInstance<Library>().forEach { it.silent = true } }

/** LibriVox has [title], read as often as there are [minutes]. */
internal fun World.freeReadings(title: String, author: String, vararg minutes: Int, language: String = "en") =
    library("librivox", minutes.map { read(title, author, "Reader of $it", it, language) })

/** How often LibriVox was asked for something. */
val World.askedLibriVox: Int get() = (sources["librivox"] as Library).asked.get()

private fun World.library(id: String, books: List<FoundBook>) {
    sources[id] = Library(this, books)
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
    val asked = AtomicInteger()

    override val catalogue get() = this

    override fun books(): Flow<List<FoundBook>> = emptyFlow()

    override suspend fun open(copy: Copy) = Opened.There(world.server.url("/free/${copy.id}.${copy.format}"))

    override suspend fun find(text: String, language: String?, audio: Boolean?, limit: Int): List<FoundBook> {
        asked.incrementAndGet()
        if (silent || world.offline) throw SourceProblem.Unreachable("free.example", null)
        val words = text.lowercase(Locale.ROOT)
        return all.filter {
            (language == null || it.language == language) && (audio == null || audio == (it.minutes != null)) &&
                (words in it.title.lowercase(Locale.ROOT) || words in it.author.lowercase(Locale.ROOT))
        }.take(limit)
    }

    override suspend fun ofGenre(genre: Genre, language: String?, audio: Boolean?, limit: Int) = find(
        "",
        language,
        audio,
        Int.MAX_VALUE
    ).filter { book -> book.genres.any { Genre.of(it) == genre } }.take(limit)
}
