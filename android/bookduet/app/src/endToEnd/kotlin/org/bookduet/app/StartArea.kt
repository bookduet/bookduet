package org.bookduet.app

import org.bookduet.app.world.DrawnFiles
import org.bookduet.app.world.FirstStart
import org.bookduet.app.world.files
import org.bookduet.testing.sample

object StartArea : Area('A') {

    init {
        at("A1", FirstStart) {}
        walkFrom("A1", "A2", DrawnFiles) {
            tap("A1", "Books on this phone")
            listOf("Books" to "191", "Download" to "214").forEach { (folder, books) ->
                world.phone.folder = world.files.picked(folder)
                tap("A2", "Add a folder")
                // The button moves down when the folder comes, and a folder isn't looked through twice at once.
                soon { exists("$books books found") && !exists("Looking for books…") }
            }
            world.phone.asked.clear()
        }
        listOf("Books", "Download").forEach { folder ->
            tapping("A2", folder, "find a new book in it", before = {
                world.files.put("$folder/new.epub", sample("alice.epub"))
            }) { exists("215 books found") }
        }
        tapping("A2", "Remove", "take the books of the folder with it") { exists("23 books found") }
        from("A1", "A3", "Look around first")
        from("A2", "A4", "3 can't be opened")
    }
}
