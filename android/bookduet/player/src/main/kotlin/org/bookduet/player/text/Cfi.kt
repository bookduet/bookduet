package org.bookduet.player.text

/** Where something is in a book, as the reader's page writes it, so that two places can be compared. */
internal class Cfi private constructor(private val steps: List<Int>) : Comparable<Cfi> {

    override fun compareTo(other: Cfi): Int =
        steps.zip(other.steps).map { (one, another) -> one.compareTo(another) }.find { it != 0 }
            ?: steps.size.compareTo(other.steps.size)

    /** Whether [other] is this place, or in this element. */
    operator fun contains(other: Cfi): Boolean =
        other.steps.size >= steps.size && other.steps.subList(0, steps.size) == steps

    companion object {
        /** The start of [text] when it is a stretch. Null when it isn't a place in a book. */
        fun of(text: String): Cfi? {
            val inside = text.removeSurrounding("epubcfi(", ")").takeIf { it != text } ?: return null
            val parts = inside.replace(Asserted, "").split(',')
            val steps = (parts[0] + parts.getOrElse(1) { "" }).split('/', '!', ':').filter { it.isNotEmpty() }
            return Cfi(steps.map { it.toIntOrNull() ?: return null })
        }

        /** The names of elements and the words around a place, which only help to find it in a changed book. */
        private val Asserted = Regex("\\[(\\^.|[^]^])*]|[~@][\\d.:]+")
    }
}
