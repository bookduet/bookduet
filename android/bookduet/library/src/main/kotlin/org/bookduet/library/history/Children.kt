package org.bookduet.library.history

import org.bookduet.sources.Genre
import org.bookduet.store.plainText

/** What shops, libraries and readers call books for children: genres, shelves and tags. */
private val Kinds = listOf(
    "children", "childrens", "kids", "picture book", "picture books", "early reader", "middle grade", "ages 3",
    "ages 6", "дет", "малыш", "сказк", "для детей", "kinderbuch", "kinderbucher", "enfants", "jeunesse"
).map(::plainText)

/** Said of books for grown-ups too, though they have one of the words above. */
private val NotKinds = listOf("детектив", "детек").map(::plainText)

/** Many histories name no genre, so the authors most often read to children are here by name. */
private val Authors = setOf(
    "Julia Donaldson", "Eric Carle", "Dr. Seuss", "Beatrix Potter", "Enid Blyton", "Roger Hargreaves", "Eric Hill",
    "Francesca Simon", "Jeff Kinney", "Dav Pilkey", "David Walliams", "Mo Willems", "Maurice Sendak", "Judith Kerr",
    "Lauren Child", "Oliver Jeffers", "Michael Rosen", "Nick Butterworth", "Rod Campbell", "Lucy Cousins",
    "Астрид Линдгрен", "Astrid Lindgren", "Tove Jansson", "Туве Янссон", "Корней Чуковский", "Агния Барто",
    "Самуил Маршак", "Николай Носов", "Сергей Михалков", "Владимир Сутеев", "Эдуард Успенский", "Виктор Драгунский",
    "Борис Заходер", "Григорий Остер", "Свен Нурдквист", "Sven Nordqvist"
).map(::plainText).toSet()

/** What is written for teenagers, which shops keep beside the books for children. */
private val Teens = listOf("young adult", "teen", "подростк").map(::plainText)

/** Whether who reads or likes this genre reads books for children. */
fun isForChildren(genre: String): Boolean = looksForChildren("", listOf(genre)) ||
    (Genre.of(genre) == Genre.Children && Teens.none { it in plainText(genre) })

/** Whether a book looks like one for children. It is only a guess, which the reader sees and can change. */
fun looksForChildren(author: String, kinds: List<String>): Boolean =
    plainText(author) in Authors || kinds.map(::plainText).any { kind ->
        Kinds.any { " $kind".contains(" $it") } && NotKinds.none { " $kind".contains(" $it") }
    }
