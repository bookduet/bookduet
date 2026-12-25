package org.bookduet.screen.settings.notices

import android.app.ActivityManager
import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import org.bookduet.library.AtStart
import org.bookduet.library.Ready
import org.bookduet.library.Settings
import org.bookduet.nav.To
import org.bookduet.screen.settings.R
import org.bookduet.store.Books
import org.bookduet.store.NewsRows
import org.bookduet.store.SavingState
import org.bookduet.store.Savings

/** Tells of downloads when the last of them is done, all in one notification, and of voices. */
@ContributesBinding(AppScope::class, binding = binding<Ready>())
@ContributesIntoSet(AppScope::class, binding = binding<AtStart>())
@SingleIn(AppScope::class)
@Inject
class WhenReady(
    private val context: Context,
    private val savings: Savings,
    private val books: Books,
    private val rows: NewsRows,
    private val notices: Notices,
    private val settings: Settings,
    private val scope: CoroutineScope
) : Ready,
    AtStart {

    private val questions = Channel<Unit>(Channel.CONFLATED)

    /** Each is to ask the reader whether the app may notify: there is one at most. */
    val asks: Flow<Unit> = questions.receiveAsFlow()

    override suspend fun awaited() {
        if (notices.allowed() || !settings.of(NoticeChoices.Ready).first() ||
            settings.of(NoticeChoices.Asked).first()
        ) {
            return
        }
        settings.set(NoticeChoices.Asked, true)
        questions.send(Unit)
    }

    /** Watches the downloads. */
    override fun start() {
        val asked = mutableSetOf<Long>()
        val waited = savings.all().map { all -> all.filter { it.state != SavingState.Failed }.map { it.copy }.toSet() }
        scope.launch {
            waited.collect { now ->
                if (asked.isEmpty() && now.isNotEmpty()) awaited()
                asked += now
                if (now.isNotEmpty() || asked.isEmpty()) return@collect
                val done = asked.mapNotNull { rows.savedAs(it) }.distinct().map { it.title }
                asked.clear()
                if (done.isNotEmpty()) tell(R.plurals.notice_saved, done, To.Downloads)
            }
        }
    }

    override suspend fun voice(work: Long) {
        val title = books.work(work).first()?.title ?: return
        tell(R.plurals.notice_voice, listOf(title), To.AiVoice(work))
    }

    private suspend fun tell(what: Int, titles: List<String>, opens: To) {
        if (inFront() || !settings.of(NoticeChoices.Ready).first()) return
        val title = context.resources.getQuantityString(what, titles.size, titles.first(), titles.size)
        notices.show(Notice(Notice.About.Ready, title, if (titles.size > 1) titles else emptyList(), opens))
    }

    /** In the app the reader sees it happen. */
    private fun inFront(): Boolean = ActivityManager.RunningAppProcessInfo().also(ActivityManager::getMyMemoryState)
        .importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
}
