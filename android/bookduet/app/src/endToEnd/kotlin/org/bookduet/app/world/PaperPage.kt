package org.bookduet.app.world

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.View
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import org.bookduet.file.BookFiles
import org.bookduet.screen.reader.page.Bounds
import org.bookduet.screen.reader.page.FromPage
import org.bookduet.screen.reader.page.Page
import org.bookduet.screen.reader.page.ToPage

/** What a book says about itself: its chapters and where they start, and where [found] words are. */
class Paper(
    val chapters: List<Triple<String, Int, Double>> = emptyList(),
    val characters: Int = 0,
    val found: Map<FromPage.Found.Hit, Double> = emptyMap()
)

/** Answers in place of the web view, which only a phone has: the same messages, about [paper], and nothing drawn. */
class PaperPage(context: Context, private val paper: Paper) : Page {
    private val said = Channel<FromPage>(Channel.UNLIMITED)
    private var bookmarks = emptyList<String>()
    private var at = 0.0

    override val view = View(context)
    override val says: Flow<FromPage> = said.receiveAsFlow()

    init {
        said.trySend(FromPage.Ready)
    }

    override fun tell(message: ToPage) {
        when (message) {
            is ToPage.Open -> open(message.fraction ?: 0.0)
            is ToPage.GoTo -> goTo(placeOf(message))
            is ToPage.ShowFound -> goTo(where(message.cfi))
            is ToPage.Bookmarks -> {
                bookmarks = message.items.map { it.id }
                move(at)
            }
            is ToPage.Search -> {
                said.trySend(FromPage.Found(message.searchId, listOf(FromPage.Found.Group(paper.found.keys.toList()))))
                said.trySend(FromPage.SearchDone(message.searchId, paper.found.size, false))
            }
            ToPage.Measure -> {
                val places = paper.chapters.mapIndexed { index, chapter -> FromPage.Measured.At(index, chapter.third) }
                said.trySend(FromPage.Measured(listOf(0.0, 1.0), places, paper.characters))
            }
            is ToPage.Where -> said.trySend(FromPage.Where(message.asked, message.cfis.associateWith(::where)))
            ToPage.ClearSelection -> said.trySend(FromPage.Unselected)
            else -> Unit
        }
    }

    private fun placeOf(to: ToPage.GoTo) =
        to.fraction ?: to.href?.let { paper.chapters[it.toInt()].third } ?: to.cfi?.let(::where) ?: at

    private fun open(at: Double) {
        val toc = paper.chapters.mapIndexed { index, (title, depth) ->
            FromPage.Opened.Entry(index, title, "$index", depth)
        }
        said.trySend(FromPage.Opened(toc))
        move(at)
    }

    /** The reader holds [word], which is somewhere on the upper half of the page. */
    fun hold(word: String, place: String?) {
        said.trySend(FromPage.Selected(place ?: "$Own$at)", word, AboveMiddle))
    }

    private fun where(cfi: String) = paper.found.entries.find { it.key.cfi == cfi }?.value
        ?: cfi.removeSurrounding(Own, ")").toDoubleOrNull() ?: at

    /** It takes the page a moment, in which it is still where it was. */
    private fun goTo(place: Double) {
        Handler(Looper.getMainLooper()).post { move(place, byHost = true) }
    }

    private fun move(to: Double, byHost: Boolean = false) {
        at = to
        val here = paper.chapters.indexOfLast { it.third <= to }.takeIf { it >= 0 }
        said.trySend(FromPage.Moved("$Own$to)", to, 0, tocId = here, byHost = byHost, bookmarkIds = bookmarks))
    }

    override fun serve(book: BookFiles) = "/book/"

    override fun close() {
        said.close()
    }

    private companion object {
        /** How a place it names itself starts: what follows is how far it is. */
        const val Own = "epubcfi(/6/2!/"
        val AboveMiddle = Bounds(left = 0.3, top = 0.3, right = 0.6, bottom = 0.33)
    }
}
