package org.bookduet.source.gutenberg

import org.bookduet.sources.Genre

/**
 * The genres of a book, by the bookshelves it is on and by its subjects. A subject with a part, such as "Whales --
 * Fiction", says what a book is about and not what it is. The names are few, and each is looked at once.
 */
internal class Kinds {
    private val known = HashMap<String, List<Genre>>()

    fun of(subjects: String, bookshelves: List<String>): Set<Genre> =
        (bookshelves + subjects.split("; ").filterNot { " -- " in it })
            .flatMap { name -> known.getOrPut(name) { listOfNotNull(Genre.of(name)) } }.toSet()
}
