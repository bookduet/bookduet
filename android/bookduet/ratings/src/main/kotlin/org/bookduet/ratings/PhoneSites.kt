package org.bookduet.ratings

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withTimeoutOrNull
import org.bookduet.library.Settings
import org.bookduet.library.choice
import org.bookduet.server.Advice
import org.bookduet.server.Asked
import org.bookduet.server.BookName
import org.bookduet.server.ScoreDetails
import org.bookduet.server.ScoreOf
import org.bookduet.server.Scores
import org.bookduet.server.Sites
import org.bookduet.store.Answers

/** What a phone without a server finds out by itself: it asks each [RatingSite] about a book once a month. */
@SingleIn(AppScope::class)
@Inject
@Suppress("TooManyFunctions", "LongParameterList") // One for each question, and what it needs for them.
class PhoneSites(
    sites: Set<RatingSite>,
    answers: Answers,
    private val settings: Settings,
    clock: Clock,
    private val advice: Advice,
    private val connection: Connection,
    scope: CoroutineScope
) {
    data class Turned(val site: RatingSite, val isOn: Boolean, val isReady: Boolean) {
        val works get() = isOn && isReady
    }

    private val answers = SiteAnswers(answers, clock)
    private val all = sites.sortedBy { it.place }
    private val queues = all.associate { site ->
        site.id to SiteQueue(site, clock, scope, { mayAsk(site) }, ::isOnline) { book, rated ->
            this.answers.keep(site, book, rated)
        }
    }

    /** Every site, as the reader has it. */
    val sites: Flow<List<Turned>> = if (all.isEmpty()) flowOf(emptyList()) else {
        combine(all.map(::turned)) { it.toList() }.distinctUntilChanged()
    }

    /** Comes when there is a network again: the sites can be asked at once, however long they were silent. */
    internal val back: Flow<Unit> = connection.back.onEach { queues.values.forEach(SiteQueue::connected) }

    private fun turned(site: RatingSite): Flow<Turned> =
        combine(settings.of(on(site.id)), site.isReady) { on, isReady -> Turned(site, on, isReady) }

    /** What waits is forgotten as soon as the reader wants no ratings, or when a server asks from now on. */
    private suspend fun mayAsk(site: RatingSite) = turned(site).first().works && !advice.there.first() &&
        settings.of(RatingChoices.Shown).first() != RatingChoices.Show.No

    /** Whether nobody would answer now. */
    internal suspend fun areAway() = !isOnline() || working().all { queues.getValue(it.id).isAway }

    private suspend fun isOnline() = connection.online.first()

    /** Comes back when no site has anything to do. */
    internal suspend fun quiet() {
        while (queues.values.any { !it.isIdle }) delay(LookEvery)
    }

    private suspend fun working() = sites.first().filter { it.works }.map { it.site }

    /** Also when a server is the one that asks: the reader's no counts for both. */
    suspend fun isOn(site: String): Boolean = settings.of(on(site)).first()

    suspend fun turn(site: String, isOn: Boolean) = settings.set(on(site), isOn)

    /** What is known now, in the order of [books]. With [look] the sites are asked about the rest. */
    suspend fun scores(books: List<BookName>, look: Boolean): Scores {
        val asked = working()
        val about = answers.about(books, asked)
        // By site, as each has a queue of its own.
        val due = asked.associate { site ->
            site.id to books.filter { book ->
                book.canBeFound && about[site, book]?.isOld != false
            }
        }
        val asks = look && isOnline()
        if (asks) due.forEach { (site, books) -> queues.getValue(site).want(books) }
        val open = due.values.flatten().toSet()
        val looking = due.flatMap { (site, books) -> books.filter(queues.getValue(site)::mayAnswer) }.toSet()
        return Scores(
            scores = books.map { book -> about.marks(asked, book).score() },
            looking = if (asks) books.indices.filter { books[it] in looking } else emptyList(),
            settled = if (asked.isEmpty()) emptyList() else books.indices.filter { books[it] !in open }
        )
    }

    private fun List<Mark>.score() = scoreOf(this)?.let { ScoreOf("", it, sumOf(Mark::ratings)) }

    /** The score of [book] as the kept answers make it, and what each site says itself. */
    internal suspend fun behind(book: BookName, isBusy: Boolean = true): Asked<ScoreDetails> =
        Asked(answers.behind(book, working()), isBusy)

    /** What each site said of [book]. With [again] those that had no rating are asked anew, and waited for a while. */
    internal suspend fun said(book: BookName, again: Boolean): Sites {
        val now = sites.first().filter { it.isReady || it.site.canBeReady }
        val isOnline = isOnline()
        val asked = now.filter { it.works }.map { it.site }
        if (again && isOnline && book.canBeFound) askAgain(asked, book)
        val about = answers.about(listOf(book), asked)
        return Sites(
            now.map { (site, isOn, isReady) ->
                val answer = about[site, book]
                val reply = when {
                    !isOn -> Sites.Reply.Off
                    !isReady -> Sites.Reply.SignIn
                    answer == null -> if (isOnline) whyNot(site, book) else Sites.Reply.Silent
                    answer.rated == null -> Sites.Reply.Missing
                    else -> if (answer.isRated) Sites.Reply.Rated else Sites.Reply.Unrated
                }
                Sites.Site(site.id, site.name, reply, answer?.at)
            }
        )
    }

    private fun whyNot(site: RatingSite, book: BookName) =
        if (queues.getValue(site.id).mayAnswer(book)) Sites.Reply.NotYet else Sites.Reply.Silent

    private suspend fun askAgain(asked: List<RatingSite>, book: BookName) {
        val before = answers.about(listOf(book), asked)
        val open = asked.filter { before[it, book]?.isRated != true }
        open.forEach { queues.getValue(it.id).want(listOf(book)) }
        val _ = withTimeoutOrNull(Patience) {
            while (true) {
                val now = answers.about(listOf(book), open)
                val isOver = open.all { site ->
                    now[site, book]?.at != before[site, book]?.at || !queues.getValue(site.id).mayAnswer(book)
                }
                if (isOver) break
                delay(LookEvery)
            }
        }
    }

    /** Any answer has to have the same author. Without one, asking would only tell the sites what the reader has. */
    private val BookName.canBeFound get() = author.isNotBlank()

    suspend fun tidy() = answers.tidy()

    private companion object {
        val Patience = 20.seconds
        val LookEvery = 500.milliseconds

        fun on(site: String) = choice("ratings.on.$site", true)
    }
}
