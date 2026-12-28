package org.bookduet.screen.settings.notices

import dev.zacsweers.metro.Inject
import java.time.Clock
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import org.bookduet.library.Following
import org.bookduet.library.Settings
import org.bookduet.nav.BookRef
import org.bookduet.nav.To
import org.bookduet.server.Advice
import org.bookduet.server.BookName
import org.bookduet.server.KnownBook
import org.bookduet.server.Told
import org.bookduet.store.Answer
import org.bookduet.store.Answers
import org.bookduet.store.NewsRows
import org.bookduet.store.Nexts
import org.bookduet.store.Work

/** Something new about a book, and where to look at it. */
data class News(val kind: Kind, val title: String, val author: String, val opens: To) {
    enum class Kind { NextInSeries, NewByAuthor, NowAsAudio }
}

/**
 * Finds what is new, for the kinds that are turned on. Our server is asked about the reader's series and authors, and
 * what it names for the first time is news. The first answer about a series is never news: it is what there was.
 */
@Inject
class NewsFinder(
    private val rows: NewsRows,
    private val nexts: Nexts,
    private val advice: Advice,
    private val following: Following,
    private val answers: Answers,
    private val settings: Settings,
    private val clock: Clock
) {
    suspend fun find(): List<News> = buildList {
        if (settings.of(NoticeChoices.NextInSeries).first()) addAll(inSeries())
        if (settings.of(NoticeChoices.NewByAuthors).first()) addAll(byAuthors())
        if (settings.of(NoticeChoices.GetsAudio).first()) addAll(asAudio())
    }.distinctBy { it.title to it.author }

    private suspend fun inSeries() = rows.series(MostSeries).flatMap { (series, author) ->
        val books = answerTo(advice.series(series, author))?.books.orEmpty()
        firstNamed("series $series $author", books).map { it.news(News.Kind.NextInSeries, To.Series(series, author)) }
    }

    private suspend fun byAuthors() = following.authors.first().take(MostAuthors).flatMap { author ->
        val books = answerTo(advice.author(author))?.books.orEmpty()
        firstNamed("author $author", books).map { it.news(News.Kind.NewByAuthor, To.Author(author)) }
    }

    /** A book the reader had only as text the last time, and that can now be heard: here, or in a shop. */
    private suspend fun asAudio(): List<News> {
        val before = seen(Silent)?.mapNotNull { it.toLongOrNull() }.orEmpty()
        val here = rows.withAudio(before)
        val silent = rows.withoutAudio(MostBooks)
        val sold = silent.chunked(Together).flatMap { books ->
            val matches = advice.match(books.map { BookName(it.title, it.author, it.isbn, it.language) })?.matches
            books.zip(
                matches.orEmpty()
            ).filter { (_, match) -> match.sure && match.book?.audio == true }.map { it.first }
        }
        val told = (here + sold).map { it.id }.toSet()
        remember(Silent, silent.map { it.id }.filterNot(told::contains).map { "$it" })
        return (here + sold.filter { it.id in before }).map { it.news() }
    }

    /** The [books] that are out, that nobody named before under [topic], and that the reader doesn't have. */
    private suspend fun firstNamed(topic: String, books: List<KnownBook>): List<KnownBook> {
        val out = books.filter { (it.year ?: 0) <= LocalDate.now(clock).year }
        if (out.isEmpty()) return emptyList()
        val before = seen(topic)
        remember(topic, (before.orEmpty() + out.map { it.key }).distinct())
        if (before == null) return emptyList()
        val new = out.filter { it.key !in before }
        val had = nexts.yours(new.map { it.title to it.author })
        return new.filterIndexed { index, _ -> index !in had }
    }

    private suspend fun seen(topic: String): List<String>? = answers.to("news $topic").first()?.body?.lines()

    private suspend fun remember(topic: String, keys: List<String>) =
        answers.put(Answer("news $topic", keys.joinToString("\n"), clock.millis()))

    /** Only what the server says now: what it said before has been looked at. */
    private suspend fun <T> answerTo(question: Flow<Told<T>>): T? = question.firstOrNull { !it.old }?.what

    private fun KnownBook.news(kind: News.Kind, opens: To) = News(kind, title, author, opens)

    private fun Work.news() = News(News.Kind.NowAsAudio, title, author, To.Book(BookRef.Yours(id)))

    private companion object {
        const val Silent = "audio"

        // Enough for a keen reader, and still a few seconds of the server's evening.
        const val MostSeries = 50
        const val MostAuthors = 100
        const val MostBooks = 300
        const val Together = 100
    }
}
