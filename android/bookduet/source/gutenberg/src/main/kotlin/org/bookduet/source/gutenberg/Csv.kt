package org.bookduet.source.gutenberg

import java.io.Reader

/** The rows of a table with commas. In quotes a field can have commas, line ends, and a quote written twice. */
internal fun csv(from: Reader): Sequence<List<String>> = sequence {
    val row = mutableListOf<String>()
    val field = StringBuilder()
    var quoted = false
    var last = ','
    while (true) {
        val read = from.read()
        val letter = read.toChar()
        when {
            read < 0 -> break
            letter == '"' -> {
                // The second of two is a quote of the text.
                if (!quoted && last == '"') field.append(letter)
                quoted = !quoted
            }
            quoted -> field.append(letter)
            letter == ',' || letter == '\n' -> {
                row += field.toString().trimEnd('\r')
                field.clear()
                if (letter == '\n') {
                    yield(row.toList())
                    row.clear()
                }
            }
            else -> field.append(letter)
        }
        last = letter
    }
    if (row.isNotEmpty() || field.isNotEmpty()) yield(row + field.toString())
}
