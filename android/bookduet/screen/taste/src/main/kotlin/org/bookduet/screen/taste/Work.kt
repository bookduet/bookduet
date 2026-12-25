package org.bookduet.screen.taste

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.bookduet.library.history.HistoryProblem
import org.bookduet.sources.SourceProblem
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText

/** Something that takes a while: how many books it has so far, or why it stopped. */
data class Work(val busy: Boolean = false, val soFar: Int = 0, val problem: Exception? = null)

/** One thing at a time that takes a while. It goes on to its end when the reader leaves the screen meanwhile. */
open class Working(private val app: CoroutineScope) : ViewModel() {
    private val now = MutableStateFlow(Work())
    val work: StateFlow<Work> = now

    protected fun soFar(books: Int) = now.update { it.copy(soFar = books) }

    /** [then] is only for a reader who is still here. */
    fun <T> start(what: suspend () -> T, then: (T) -> Unit = {}) {
        if (now.value.busy) return
        now.value = Work(busy = true)
        viewModelScope.launch {
            val done = app.async { attempt(what) }.await()
            now.value = Work(problem = done.exceptionOrNull() as? Exception)
            done.onSuccess(then)
        }
    }

    private suspend fun <T> attempt(what: suspend () -> T): Result<T> = try {
        Result.success(what())
    } catch (problem: HistoryProblem) {
        Result.failure(problem)
    } catch (problem: SourceProblem) {
        Result.failure(problem)
    }
}

/** What goes on, or what went wrong, where the reader is looking: at the bottom, over the buttons. */
@Composable
internal fun WorkNote(work: Work, modifier: Modifier = Modifier) {
    val problem = work.problem
    Column(modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        if (work.busy) {
            LinearProgressIndicator()
            SoftText(
                if (work.soFar == 0) {
                    stringResource(R.string.bring_reading)
                } else {
                    pluralStringResource(R.plurals.bring_so_far, work.soFar, work.soFar)
                },
                Modifier.padding(top = 8.dp)
            )
        } else if (problem != null) {
            Text(
                problemText(problem),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

/** For a list, which has no sides of its own. */
@Composable
internal fun WorkInList(work: Work) = WorkNote(work, Modifier.padding(horizontal = Side, vertical = 8.dp))

@Composable
internal fun problemText(problem: Exception): String = when (problem) {
    is HistoryProblem.NotAHistory -> stringResource(R.string.problem_not_a_history)
    is HistoryProblem.Empty -> stringResource(R.string.problem_empty)
    is HistoryProblem.Damaged -> stringResource(R.string.problem_damaged)
    is HistoryProblem.TooLarge -> stringResource(R.string.problem_too_large)
    is SourceProblem.Unreachable -> stringResource(R.string.problem_unreachable, problem.host)
    is SourceProblem.WrongLogin -> stringResource(R.string.taste_problem_login)
    else -> stringResource(R.string.taste_problem_other)
}

@Composable
internal fun books(count: Int): String = pluralStringResource(R.plurals.taste_books, count, count)
