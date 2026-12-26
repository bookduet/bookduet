@file:Suppress("MagicNumber") // Where things are in the format, and its bits.

package org.bookduet.player.text.kindle

import java.io.IOException
import java.nio.charset.Charset

/** One entry of an [Index]: its name, and numbers by what they are about. */
internal class Entry(val name: String, private val numbers: Map<Int, List<Int>>) {
    fun all(about: Int): List<Int> = numbers[about].orEmpty()

    fun first(about: Int): Int? = all(about).firstOrNull()
}

/** A table of a Kindle book: of its parts, or of its chapters. */
internal class Index private constructor(val entries: List<Entry>, private val labels: Map<Int, String>) {

    fun label(at: Int?): String = labels[at].orEmpty()

    /** What an entry has numbers about. */
    private class Tag(val about: Int, val each: Int, val mask: Int, val isEnd: Boolean)

    companion object {
        /** The table that starts in record [at]. */
        fun of(records: (Int) -> ByteArray, at: Int, letters: Charset): Index {
            val head = records(at).apply { mustBe("INDX") }
            val parts = head.int(24)
            val tagsAt = head.int(4)
            val tags = List(((head.int(tagsAt + 4) - 12) / 4).coerceAtMost(head.size)) {
                val tag = tagsAt + 12 + it * 4
                Tag(head.byte(tag), head.byte(tag + 1), head.byte(tag + 2), head.byte(tag + 3) and 1 == 1)
            }
            val flags = head.int(tagsAt + 8)
            val room = Room()
            val entries = (1..parts).flatMap { entriesOf(records(at + it), tags, flags, room) }
            val labels = buildMap {
                repeat(head.int(52)) {
                    putAll(labelsOf(records(at + parts + 1 + it), it * LabelsInRecord, letters, room))
                }
            }
            return Index(entries, labels)
        }

        private fun entriesOf(record: ByteArray, tags: List<Tag>, flags: Int, room: Room): List<Entry> {
            record.mustBe("INDX")
            val list = record.int(20) + 4
            return List(record.int(24).coerceAtMost(record.size)) {
                val at = record.short(list + it * 2)
                val length = record.byte(at)
                room.take(1 + length + tags.size)
                Entry(record.latin(at + 1, length), numbersOf(record, at + 1 + length, tags, flags, room))
            }
        }

        private fun numbersOf(
            record: ByteArray,
            flagsAt: Int,
            tags: List<Tag>,
            flags: Int,
            room: Room
        ): Map<Int, List<Int>> {
            val from = Reading(record, flagsAt + flags, room)
            var flag = flagsAt
            // First how many numbers there are about each thing, or how many bytes they take; then the numbers.
            val counts = tags.mapNotNull { tag ->
                if (tag.isEnd) {
                    flag++
                    return@mapNotNull null
                }
                val value = record.byte(flag) and tag.mask
                when {
                    value == tag.mask && tag.mask.countOneBits() > 1 -> Triple(tag, 0, from.number())
                    else -> Triple(tag, (value ushr tag.mask.countTrailingZeroBits().coerceAtMost(8)) * tag.each, 0)
                }
            }
            return counts.associate { (tag, count, bytes) ->
                val end = from.at + bytes
                tag.about to if (bytes == 0) List(count) { from.number() } else from.numbersUntil(end)
            }
        }

        private fun labelsOf(record: ByteArray, first: Int, letters: Charset, room: Room) = buildMap {
            val from = Reading(record, 0, room)
            while (from.at < record.size) {
                val at = from.at
                val length = from.number()
                if (length > record.size - from.at) break
                room.take(length)
                put(first + at, String(record, from.at, length, letters))
                from.at += length
            }
        }

        private const val LabelsInRecord = 0x10000
    }
}

/** How much a table may still hold. In a file that isn't honest many entries are in one place. */
private class Room {
    private var left = Most

    fun take(some: Int) {
        left -= some
        if (some < 0 || left < 0) throw IOException("Too much in a table")
    }

    private companion object {
        /** That of a thick book has some hundred thousand letters and numbers. */
        const val Most = 2_000_000
    }
}

/** Numbers of one to four bytes, seven bits in each. The last byte of a number has its highest bit set. */
private class Reading(private val record: ByteArray, var at: Int, private val room: Room) {
    fun number(): Int {
        room.take(1)
        if (at >= record.size) throw IOException("The record is over")
        var number = 0
        repeat(4) {
            if (at == record.size) return number
            val byte = record.byte(at++)
            number = (number shl 7) or (byte and 0x7F)
            if (byte and 0x80 != 0) return number
        }
        return number
    }

    fun numbersUntil(end: Int): List<Int> = buildList { while (at < minOf(end, record.size)) add(number()) }
}
