package org.bookduet.screen.book

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.text.NumberFormat
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.bookduet.nav.BookRef
import org.bookduet.server.BookName
import org.bookduet.server.ScoreDetails
import org.bookduet.server.asked
import org.bookduet.server.bookName
import org.bookduet.server.settled
import org.bookduet.ui.ActionRow
import org.bookduet.ui.Heading
import org.bookduet.ui.LinkText
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.PlainRow
import org.bookduet.ui.R as UiR
import org.bookduet.ui.ScoreBadge
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText
import org.bookduet.ui.StarRow
import org.bookduet.ui.lengthText
import org.bookduet.ui.numberText
import org.bookduet.ui.ratingsText
import org.bookduet.ui.scoreText

data class ScoresState(
    val details: ScoreDetails? = null,
    /** The reader's own. */
    val stars: Int? = null,
    val there: Boolean = true,
    val busy: Boolean = true,
    val failed: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
class ScoresModel(
    private val parts: BookParts,
    private val more: BookAdvice,
    private val elsewhere: ElsewhereParts,
    private val book: BookRef
) : ViewModel() {
    private val tries = MutableStateFlow(0)

    /** Null for the moment most answers take. */
    val state: StateFlow<ScoresState?> = flow {
        val name = nameOf() ?: return@flow
        val told = tries.flatMapLatest { more.advice.score(name).asked().settled { it.busy && it.told == null } }
        emitAll(
            combine(told, stars(), more.advice.there) { asked, stars, there ->
                ScoresState(asked.what, stars, there, there && asked.busy, there && asked.failed)
            }
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), null)

    fun again() = tries.update { it + 1 }

    /** The screen may be left right after a tap, which counts all the same. */
    fun rate(stars: Int?) {
        viewModelScope.launch(NonCancellable) {
            when (book) {
                is BookRef.Yours -> more.opinions.rate(book.work, stars)
                is BookRef.Elsewhere -> elsewhere.others.of(book.id).first()?.let { elsewhere.said.rate(it, stars) }
            }
        }
    }

    private suspend fun nameOf(): BookName? = when (book) {
        is BookRef.Yours -> parts.shelf.book(book.work).first()?.work?.bookName()
        is BookRef.Elsewhere -> elsewhere.others.of(book.id).first()?.bookName()
    }

    private fun stars(): Flow<Int?> = when (book) {
        is BookRef.Yours -> parts.shelf.book(book.work).map { it?.reading?.stars }
        is BookRef.Elsewhere -> flow {
            val other = elsewhere.others.of(book.id).first() ?: return@flow emit(null)
            emitAll(elsewhere.said.of(other).map { it?.stars?.toInt() })
        }
    }
}

data class ScoresTaps(
    /** Opens the page of the book at one of the sites. */
    val onSite: (String) -> Unit,
    val onRate: (Int?) -> Unit,
    val onServer: () -> Unit,
    val onAgain: () -> Unit,
    val onBack: () -> Unit
)

/** D3 */
@Composable
internal fun ScoresScreen(state: ScoresState?, taps: ScoresTaps) {
    val details = state?.details
    Page("D3", stringResource(R.string.ratings), taps.onBack) {
        if (state == null) return@Page item { Busy() }
        if (details != null) {
            item { InAll(details) }
            details.sources.forEach { site -> item(key = site.id) { Site(site, taps.onSite) } }
            item { Note(stringResource(R.string.same_scale)) }
            if (details.narrations.isNotEmpty()) item { Heading(stringResource(R.string.narrators)) }
            details.narrations.forEach { one -> item(key = "by ${one.narrator}") { Narration(one) } }
        }
        when {
            !state.there -> item {
                Note(stringResource(R.string.scores_need_server))
                LinkText(stringResource(R.string.add_server), taps.onServer, Modifier.padding(start = 8.dp))
            }
            state.failed -> item {
                Note(stringResource(if (details == null) R.string.no_ratings else R.string.server_silent))
                LinkText(stringResource(R.string.try_again), taps.onAgain, Modifier.padding(start = 8.dp))
            }
            state.busy && details == null -> item { Busy() }
        }
        item {
            Heading(stringResource(R.string.yours))
            StarRow(state.stars, taps.onRate, Modifier.padding(horizontal = 12.dp))
        }
    }
}

@Composable
private fun InAll(details: ScoreDetails) = Row(
    Modifier.fillMaxWidth().padding(horizontal = Side, vertical = 12.dp),
    Arrangement.spacedBy(16.dp),
    Alignment.CenterVertically
) {
    Text(scoreText(details.score), style = MaterialTheme.typography.displayMedium)
    Column {
        val ratings =
            pluralStringResource(R.plurals.all_ratings, details.ratings, numberText(details.ratings))
        val from = pluralStringResource(
            R.plurals.from_sources,
            details.sources.size,
            ratings,
            numberText(details.sources.size)
        )
        SoftText(from + "\n" + stringResource(R.string.typical, scoreText(details.typical)))
    }
}

/** What the site itself says, and at the end the same on our scale. */
@Composable
private fun Site(site: ScoreDetails.OfSource, onSite: (String) -> Unit) {
    val own = stringResource(
        R.string.of_most,
        NumberFormat.getInstance().format(site.value),
        numberText(site.outOf),
        ratingsText(site.ratings)
    )
    val address = site.address
    if (address == null) {
        PlainRow(site.name, text = own) { ScoreBadge(site.ours) }
    } else {
        ActionRow(site.name, { onSite(address) }, text = own, icon = UiR.drawable.ic_globe) { ScoreBadge(site.ours) }
    }
}

@Composable
private fun Narration(one: ScoreDetails.Narration) = PlainRow(
    one.narrator,
    text = listOfNotNull(ratingsText(one.ratings), one.minutes?.let { lengthText(it) }, one.shop).joinToString(", "),
    icon = UiR.drawable.ic_headphones
) { ScoreBadge(one.score) }
