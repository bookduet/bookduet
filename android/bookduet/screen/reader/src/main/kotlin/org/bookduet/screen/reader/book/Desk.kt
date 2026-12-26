package org.bookduet.screen.reader.book

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.bookduet.library.Aloud
import org.bookduet.library.Listening
import org.bookduet.library.Progress
import org.bookduet.library.Settings
import org.bookduet.library.Shelf
import org.bookduet.library.sync.Syncing
import org.bookduet.file.Opener
import org.bookduet.screen.reader.look.Fonts
import org.bookduet.screen.reader.page.Pages
import org.bookduet.sources.Saver
import org.bookduet.store.Marks
import org.bookduet.store.Places
import org.bookduet.store.Readings

/** What an open book is made with. */
@Suppress("LongParameterList") // Everything the reader's page touches.
@Inject
class Parts(
    val context: Context,
    val pages: Pages,
    val opener: Opener,
    val fonts: Fonts,
    val shelf: Shelf,
    val saver: Saver,
    val progress: Progress,
    val settings: Settings,
    val devices: Syncing,
    val places: Places,
    val readings: Readings,
    val marks: Marks,
    val listening: Listening,
    val aloud: Aloud,
    val clock: Clock,
    /** For what goes on when the book is closed. */
    val scope: CoroutineScope
)

/**
 * The open books. Several screens are about the same one: the page, its contents, its menu. Each takes it when it
 * comes and puts it back when it goes; the last one closes it. For the main thread.
 */
@SingleIn(AppScope::class)
@Inject
class Desk(private val parts: Parts) {
    private class Taken(val book: OpenBook, var by: Int = 0)

    private val open = mutableMapOf<Long, Taken>()

    fun take(work: Long, copy: Long? = null, at: String? = null): OpenBook {
        val taken = open.getOrPut(work) {
            Taken(OpenBook(work, parts, CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)))
        }
        taken.by++
        taken.book.open(copy, at)
        return taken.book
    }

    /** The book, when it is open already. It is taken as by [take]. */
    fun takeOpen(work: Long): OpenBook? = open[work]?.let { take(work) }

    fun putBack(work: Long) {
        val taken = open[work] ?: return
        if (--taken.by > 0) return
        open -= work
        taken.book.close()
    }
}
