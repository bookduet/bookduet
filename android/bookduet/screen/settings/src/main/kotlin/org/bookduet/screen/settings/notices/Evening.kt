package org.bookduet.screen.settings.notices

import android.content.Context
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.first
import org.bookduet.library.Goals
import org.bookduet.library.ReadingTime
import org.bookduet.library.Settings
import org.bookduet.library.Shelf
import org.bookduet.nav.To
import org.bookduet.screen.settings.R

/**
 * The one notification of the day: what is new, and a reminder when today does not count yet. On most days there is
 * none.
 */
@Inject
class Evening(
    private val context: Context,
    private val news: NewsFinder,
    private val notices: Notices,
    private val settings: Settings,
    private val time: ReadingTime,
    private val shelf: Shelf
) {
    suspend fun notice() {
        if (!notices.allowed()) return
        val found = news.find()
        val remind = settings.of(Goals.Remind).first() && !counts()
        when {
            found.isNotEmpty() -> notices.show(newsOf(found, remind))
            remind -> notices.show(reminder())
        }
    }

    /** Whether today counts already, by the reader's own rule for it. */
    private suspend fun counts(): Boolean =
        time.habit.first().let { habit -> time.lastDays(1).first().any(habit::counts) }

    private fun newsOf(found: List<News>, remind: Boolean): Notice {
        val one = found.singleOrNull()
        val title = one?.sentence()
            ?: context.resources.getQuantityString(R.plurals.notice_many, found.size, found.size)
        val lines = if (one == null) found.take(MostLines).map { it.sentence() } else listOf(one.author)
        val reminder = listOf(context.getString(R.string.notice_not_read)).filter { remind }
        return Notice(Notice.About.News, title, lines + reminder, one?.opens ?: To.Discover())
    }

    private suspend fun reminder(): Notice {
        val book = shelf.lastOpened().first()
        val text = book?.let { context.getString(R.string.notice_go_on, it.work.title) }
        return Notice(
            Notice.About.Reminder,
            context.getString(R.string.notice_remind),
            listOf(text ?: context.getString(R.string.notice_choose)),
            book?.let { To.Read(it.work.id) } ?: To.Home
        )
    }

    private fun News.sentence() = context.getString(
        when (kind) {
            News.Kind.NextInSeries -> R.string.notice_in_series
            News.Kind.NewByAuthor -> R.string.notice_by_author
            News.Kind.NowAsAudio -> R.string.notice_as_audio
        },
        title
    )

    private companion object {
        const val MostLines = 6
    }
}
