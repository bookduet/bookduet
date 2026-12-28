package org.bookduet.ratings

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.time.Clock
import kotlin.time.Duration.Companion.days
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.bookduet.library.Settings
import org.bookduet.library.choice
import org.bookduet.server.BookName
import org.bookduet.server.ScoreOf
import org.bookduet.server.Scores
import org.bookduet.store.Answer
import org.bookduet.store.Answers
import org.bookduet.store.samenessOf

/** What a phone without a server finds out by itself: it asks each [RatingSite] about a book once a month. */
@SingleIn(AppScope::class)
@Inject
class PhoneSites(
    sites: Set<RatingSite>,
    private val answers: Answers,
    private val settings: Settings,
    private val clock: Clock,
    scope: CoroutineScope
) {
    data class Turned(val site: RatingSite, val isOn: Boolean, val isReady: Boolean) {
        val works get() = isOn && isReady
    }

    private val all = sites.sortedBy { it.place }
    private val queues = all.associate { site ->
        site.id to SiteQueue(site, clock, scope) { book, rated -> answers.put(answer(site, book, rated)) }
    }

    /** Every site, as the reader has it. */
    val sites: Flow<List<Turned>> = if (all.isEmpty()) flowOf(emptyList()) else {
        combine(all.map(::turned)) { it.toList() }.distinctUntilChanged()
    }

    private fun turned(site: RatingSite): Flow<Turned> =
        combine(settings.of(on(site.id)), site.isReady) { on, isReady -> Turned(site, on, isReady) }

    suspend fun turn(site: String, isOn: Boolean) = settings.set(on(site), isOn)

    /** What is known now, in the order of [books]. With [look] the sites are asked about the rest. */
    suspend fun scores(books: List<BookName>, look: Boolean): Scores {
        val asked = sites.first().filter { it.works }.map { it.site }
        val kept = answers.toAll(asked.flatMap { site -> books.map { question(site, it) } }).associateBy { it.question }
        val old = clock.millis() - KeptFor.inWholeMilliseconds
        // By site, as each has a queue of its own.
        val due = asked.associate { site ->
            site.id to books.filter { book -> kept[question(site, book)].let { it == null || it.at < old } }
        }
        if (look) due.forEach { (site, books) -> queues.getValue(site).want(books) }
        val open = due.values.flatten().toSet()
        val looking = due.filterKeys { !queues.getValue(it).isAway }.values.flatten().toSet()
        return Scores(
            scores = books.map { book -> scoreOf(book, asked, kept) },
            looking = if (look) books.indices.filter { books[it] in looking } else emptyList(),
            settled = if (asked.isEmpty()) emptyList() else books.indices.filter { books[it] !in open }
        )
    }

    private fun scoreOf(book: BookName, asked: List<RatingSite>, kept: Map<String, Answer>): ScoreOf? {
        val marks = asked.mapNotNull { site ->
            kept[question(site, book)]?.rated()?.let { Mark(site.scale, it.value, it.ratings) }
        }
        return scoreOf(marks)?.let { ScoreOf("", it, marks.sumOf(Mark::ratings)) }
    }

    /** Null in it means that the site hasn't got the book. */
    private fun answer(site: RatingSite, book: BookName, rated: Rated?): Answer {
        val body = rated?.let { Json.encodeToString(Kept(it.value, it.ratings, it.address)) }.orEmpty()
        return Answer(question(site, book), body, clock.millis())
    }

    private fun Answer.rated(): Rated? =
        body.ifEmpty { null }?.let { Json.decodeFromString<Kept>(it) }?.let { Rated(it.value, it.ratings, it.address) }

    @Serializable
    private class Kept(val value: Double, val ratings: Int, val address: String? = null)

    /** Forgets what is so old that it was asked anew if anyone had looked. */
    suspend fun tidy() = answers.forget(Asked, clock.millis() - KeptFor.inWholeMilliseconds * 2)

    private companion object {
        const val Asked = "ratings/"
        val KeptFor = 30.days

        fun on(site: String) = choice("ratings.on.$site", true)

        fun question(site: RatingSite, book: BookName) =
            "$Asked${site.id}/${samenessOf(book.title, book.author) ?: book.title}"
    }
}
