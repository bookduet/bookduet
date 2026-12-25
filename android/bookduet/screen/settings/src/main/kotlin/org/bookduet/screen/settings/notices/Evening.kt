package org.bookduet.screen.settings.notices

import android.content.Context
import dev.zacsweers.metro.Inject
import java.time.Clock
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import org.bookduet.library.Choices
import org.bookduet.library.Settings
import org.bookduet.library.Shelf
import org.bookduet.nav.To
import org.bookduet.screen.settings.R
import org.bookduet.store.Sittings

/** The one notification of the day: what is new, and a reminder when nothing was read. On most days there is none. */
@Inject
class Evening(
    private val context: Context,
    private val news: NewsFinder,
    private val notices: Notices,
    private val settings: Settings,
    private val sittings: Sittings,
    private val shelf: Shelf,
    private val clock: Clock
) {
    suspend fun notice() {
        if (!notices.allowed()) return
        val found = news.find()
        val remind = settings.of(Choices.Remind).first() && !readToday()
        when {
            found.isNotEmpty() -> notices.show(newsOf(found, remind))
            remind -> notices.show(reminder())
        }
    }

    private suspend fun readToday(): Boolean {
        val morning = LocalDate.now(clock).atStartOfDay(clock.zone).toInstant().toEpochMilli()
        return sittings.between(morning, clock.millis() + 1).first().any { it.millis > 0 }
    }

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
