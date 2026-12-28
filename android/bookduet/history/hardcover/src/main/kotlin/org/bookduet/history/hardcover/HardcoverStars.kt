package org.bookduet.history.hardcover

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import kotlin.time.Duration.Companion.milliseconds
import okhttp3.OkHttpClient
import org.bookduet.library.history.AccountLogin
import org.bookduet.ratings.Rated
import org.bookduet.ratings.RatingSite
import org.bookduet.ratings.Scale
import org.bookduet.ratings.SitesBook
import org.bookduet.ratings.among
import org.bookduet.ratings.searched
import org.bookduet.server.BookName

/**
 * What its readers think of a book, for whoever is signed in there. It allows 60 questions a minute and 5,000 a day:
 * https://docs.hardcover.app/api/getting-started/, read in December 2026.
 */
@ContributesIntoSet(AppScope::class, binding = binding<RatingSite>())
@Inject
class HardcoverStars(http: OkHttpClient, private val account: Hardcover, private val login: AccountLogin) : RatingSite {
    override val id = "hardcover"
    override val name = "Hardcover"
    override val about = R.string.hardcover_books
    override val place = 3
    override val outOf = 5
    override val scale = Scale(usual = 3.95, apart = 0.27, voters = 0.95, floor = 0.15, trust = 0.7)
    override val pause = 1_100.milliseconds
    override val isReady = login.isIn(account)
    override val knowsReader = true
    override val canBeReady get() = account.signIn.possible
    private val api = HardcoverApi(http)

    override suspend fun find(book: BookName): Rated? =
        book.among(api.search(login.token(account), book.searched).map { it.toBook() })

    private fun HardcoverBook.toBook() = SitesBook(
        listOf(title),
        authors,
        Rated(rating ?: 0.0, ratings, slug?.let { "https://hardcover.app/books/$it" })
    )
}
