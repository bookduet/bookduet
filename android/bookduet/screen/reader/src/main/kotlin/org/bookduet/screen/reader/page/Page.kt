package org.bookduet.screen.reader.page

import android.content.Context
import android.view.View
import kotlinx.coroutines.flow.Flow
import org.bookduet.file.BookFiles

/** The page a book is shown on: one web view, for one book. Everything here is for the main thread. */
interface Page {
    /** Put on the screen by whoever shows the book; it moves from one place to another without starting anew. */
    val view: View

    /** Ends with [PageGone] when Android took the page away: another one has to be made. */
    val says: Flow<FromPage>

    fun tell(message: ToPage)

    /** Lets the page read [book], and says under which address. Nothing else can be read from there. */
    fun serve(book: BookFiles): String

    fun close()
}

class PageGone : Exception()

/** Makes pages. The tests that run without a phone, and so without a web view, give their own. */
fun interface Pages {
    fun page(context: Context, fonts: OwnFonts): Page
}

/** Opens a font the reader added, by its file name. Null when there is none. */
fun interface OwnFonts {
    fun open(file: String): java.io.InputStream?
}
