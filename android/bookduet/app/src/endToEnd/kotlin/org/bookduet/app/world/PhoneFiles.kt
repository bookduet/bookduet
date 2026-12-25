@file:Suppress("MagicNumber") // The numbers of the drawings.

package org.bookduet.app.world

import org.bookduet.app.World
import org.bookduet.app.foldersOf
import org.bookduet.screen.start.Started
import org.bookduet.testing.TestFolders
import org.bookduet.testing.lockedByAmazon
import org.bookduet.testing.sample

/** The app was never opened. */
val FirstStart = World.Part { database.settings().delete(Started.name) }

/** The folders of the phone, which Android's folder picker gives to the app. */
val World.files: TestFolders get() = foldersOf(this)

/** The two folders of the drawings, with real books in them: 214 that open and 3 that don't. */
val DrawnFiles = World.Part {
    val fictionBook = String(sample("kashtanka.fb2"), charset("windows-1251"))
    repeat(120) {
        val book = fictionBook.replace("<book-title>", "<book-title>Том $it. ").toByteArray(charset("windows-1251"))
        files.put("Books/Чехов/$it.fb2", book)
    }
    repeat(71) { files.put("Books/Alice/$it.epub", sample("alice.epub")) }
    repeat(9) { files.put("Download/$it.azw3", sample("alice.azw3")) }
    repeat(13) { files.put("Download/raven ${'a' + it}.mp3", sample("raven.mp3")) }
    listOf("1", "2").forEach { files.put("Download/Каштанка/$it.mp3", sample("kashtanka/$it.mp3")) }
    files.put("Books/Dune.azw", lockedByAmazon(sample("alice.azw3")))
    files.put("Books/Emma.azw3", lockedByAmazon(sample("alice.azw3")))
    files.put("Download/old-scan.fb2", sample("kashtanka.fb2").copyOf(700))
}
