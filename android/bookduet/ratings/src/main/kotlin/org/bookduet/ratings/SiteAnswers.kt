package org.bookduet.ratings

import java.time.Clock
import kotlin.time.Duration.Companion.days
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.bookduet.server.BookName
import org.bookduet.server.ScoreDetails
import org.bookduet.server.Told
import org.bookduet.store.Answer
import org.bookduet.store.Answers
import org.bookduet.store.samenessOf

/** What the sites that the phone asks itself have said, each about each book. */
internal class SiteAnswers(private val answers: Answers, private val clock: Clock) {

    /** [rated] is null when the site hasn't got the book. [isOld] when it is time to ask again. */
    class Said(val rated: Rated?, val at: Long, val isOld: Boolean) {
        val isRated get() = rated != null && rated.ratings > 0
    }

    class About(private val all: Map<String, Said>) {
        operator fun get(site: RatingSite, book: BookName): Said? = all[question(site, book)]

        /** The score of [book] that [sites] together make. */
        fun marks(sites: List<RatingSite>, book: BookName): List<Mark> =
            sites.mapNotNull { site -> get(site, book)?.rated?.let { site.mark(it) } }
    }

    suspend fun about(books: List<BookName>, sites: List<RatingSite>): About {
        val old = clock.millis() - KeptFor.inWholeMilliseconds
        val all = answers.toAll(sites.flatMap { site -> books.map { question(site, it) } })
        return About(all.associate { it.question to Said(it.rated(), it.at, it.at < old) })
    }

    /** Votes without an average say nothing. */
    suspend fun keep(site: RatingSite, book: BookName, rated: Rated?) {
        val said = rated?.let { if (it.value > 0 && it.value.isFinite()) it else Rated(0.0, 0, it.address) }
        val body = said?.let { Json.encodeToString(Kept(it.value, it.ratings, it.address)) }.orEmpty()
        answers.put(Answer(question(site, book), body, clock.millis()))
    }

    /** What the score of [book] is made of. Null when nobody rated it. */
    suspend fun behind(book: BookName, sites: List<RatingSite>): Told<ScoreDetails>? {
        val about = about(listOf(book), sites)
        val marks = about.marks(sites, book)
        val score = scoreOf(marks) ?: return null
        val each = sites.mapNotNull { site ->
            about[site, book]?.takeIf { it.isRated }?.rated?.let { said ->
                val ours = onOurScale(site.mark(said))
                ScoreDetails.OfSource(site.id, site.name, said.value, site.outOf, said.ratings, ours, said.address)
            }
        }
        return Told(ScoreDetails("", score, marks.sumOf(Mark::ratings), Typical, each), clock.millis())
    }

    /** Forgets what is so old that it was asked anew if anyone had looked. */
    suspend fun tidy() = answers.forget(Ratings, clock.millis() - KeptFor.inWholeMilliseconds * 2)

    private fun Answer.rated(): Rated? =
        body.ifEmpty { null }?.let { Json.decodeFromString<Kept>(it) }?.let { Rated(it.value, it.ratings, it.address) }

    @Serializable
    private class Kept(val value: Double, val ratings: Int, val address: String? = null)

    private companion object {
        const val Ratings = "ratings/"
        val KeptFor = 30.days

        fun RatingSite.mark(rated: Rated) = Mark(scale, rated.value, rated.ratings)

        fun question(site: RatingSite, book: BookName) =
            "$Ratings${site.id}/${samenessOf(book.title, book.author) ?: book.title}"
    }
}
