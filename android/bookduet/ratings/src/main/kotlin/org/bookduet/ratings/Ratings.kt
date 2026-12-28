package org.bookduet.ratings

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.bookduet.library.Settings
import org.bookduet.library.choice
import org.bookduet.server.Advice
import org.bookduet.server.BookName
import org.bookduet.server.Scores

/** Who says what readers think of a book. */
enum class AskedBy {
    /** The reader wants no ratings. */
    Nobody,

    /** The reader hasn't been asked yet whether the phone may ask. */
    Undecided,

    /** The phone asks a few sites itself. */
    Phone,
    Server
}

/** What readers think of books. No screen needs to know who was asked. */
interface Ratings {
    val by: Flow<AskedBy>

    /** Comes when others are asked from now on, who may know what those before didn't. */
    val changes: Flow<Unit>

    /**
     * The scores that are known now, in the order of [books], or null when nobody answers. With [look] the sites are
     * asked about the rest, and asking again later gives what they said.
     */
    suspend fun scores(books: List<BookName>, look: Boolean = true): Scores?
}

object RatingChoices {
    enum class Show { Undecided, Yes, No }

    val Shown = choice("ratings.show", Show.Undecided)
}

/** Our server when there is one: it asks more sites than a phone may, and shares what they say. Else the phone. */
@ContributesBinding(AppScope::class)
@SingleIn(AppScope::class)
@Inject
class ChosenRatings(private val advice: Advice, private val phone: PhoneSites, settings: Settings) : Ratings {
    private val working = phone.sites.map { all -> all.filter { it.works }.map { it.site.id } }.distinctUntilChanged()

    override val by: Flow<AskedBy> =
        combine(settings.of(RatingChoices.Shown), advice.there, working) { show, isServer, sites ->
            when {
                show == RatingChoices.Show.No -> AskedBy.Nobody
                isServer -> AskedBy.Server
                show == RatingChoices.Show.Undecided -> AskedBy.Undecided
                sites.isEmpty() -> AskedBy.Nobody
                else -> AskedBy.Phone
            }
        }.distinctUntilChanged()

    override val changes: Flow<Unit> =
        combine(by, working) { by, sites -> by to sites.takeIf { by == AskedBy.Phone } }
            .distinctUntilChanged().drop(1).map {}

    override suspend fun scores(books: List<BookName>, look: Boolean): Scores? = when (by.first()) {
        AskedBy.Nobody, AskedBy.Undecided -> null
        AskedBy.Phone -> phone.scores(books, look)
        AskedBy.Server -> advice.scoresNow(books, look)
    }
}
