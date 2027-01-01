package org.bookduet.player.text

import com.google.common.truth.Truth.assertThat
import java.io.InputStream
import java.util.Locale
import org.bookduet.file.BookFiles
import org.bookduet.file.PicturePages
import org.bookduet.library.WhySilent
import org.junit.Test

class PagesTest {
    private companion object {
        val Animals = listOf("dog", "horse", "cat", "raven", "mouse")
    }

    private class Printed(private vararg val pages: String?) : PicturePages {
        override val pageCount get() = pages.size
        override fun wordsOn(page: Int) = pages[page]
        override val format = BookFiles.Format.Epub
        override val entries = null
        override fun open(entry: String): InputStream? = null
        override fun close() = Unit
    }

    private fun read(vararg pages: String?) = readPages(Printed(*pages), Locale.UK)

    private fun said(vararg pages: String?) = read(*pages).chapters.flatMap { it.sentences }.map { it.text }

    @Test
    fun `lines make sentences, also over the end of a page, and each has its place`() {
        val text = read(
            "The lamplighter came down the street with his long\nladder. He was late, and it was",
            "snowing already. Nobody was there."
        )
        val sentences = text.chapters.single().sentences
        assertThat(sentences.map { it.text }).containsExactly(
            "The lamplighter came down the street with his long ladder.",
            "He was late, and it was snowing already.",
            "Nobody was there."
        ).inOrder()
        assertThat(sentences.map { it.at }).containsExactly(
            "epubcfi(/6/2!/4/2:0)",
            "epubcfi(/6/2!/4/2:10008)",
            "epubcfi(/6/4!/4/2:17)"
        ).inOrder()
        // The page is a picture, in which nothing can be marked.
        assertThat(sentences.mapNotNull { it.range }).isEmpty()
        assertThat(text.chapters.single().paragraphs()).containsExactly(3)
    }

    @Test
    fun `a word cut at the end of a line is said whole, and a dash stays`() {
        assertThat(said("It was a snow-\nstorm of the old kind, and the lamp\u0002\nlighter knew it well enough"))
            .containsExactly("It was a snowstorm of the old kind, and the lamplighter knew it well enough")
        assertThat(said("They took the train from London -\nit was a long way, as far as Paris-\nNord and beyond"))
            .containsExactly("They took the train from London - it was a long way, as far as Paris- Nord and beyond")
    }

    @Test
    fun `what is printed on every page isn't read`() {
        val pages = Animals.mapIndexed { page, animal ->
            "The Town under the Snow\nThere was a $animal in the street that night.\n1984\n" +
                "The $animal was cold.\n${page + 7}"
        }
        assertThat(said(*pages.toTypedArray()).joinToString(" ")).isEqualTo(
            Animals.joinToString(" ") { "There was a $it in the street that night. 1984 The $it was cold." }
        )
    }

    @Test
    fun `chapters are found by their titles, that may be above each page`() {
        val pages = listOf("Chapter 1", "Chapter 2").flatMap { chapter ->
            Animals.mapIndexed { page, animal -> "$chapter\nThe $animal of $chapter was asleep.\n${page + 7}" }
        }
        val text = read(*pages.toTypedArray())
        assertThat(text.chapters.map { it.title }).containsExactly("Chapter 1", "Chapter 2").inOrder()
        assertThat(text.chapters.map { it.sentences.size }).containsExactly(6, 6)
    }

    @Test
    fun `photographs of pages say nothing, even with a page added to them`() {
        val page = "There are more than forty letters on this page of the book, as on any."
        assertThat(Printed(*Array(30) { "" }).whySilent()).isEqualTo(WhySilent.Scan)
        assertThat(Printed(page, *Array(30) { "" }).whySilent()).isEqualTo(WhySilent.Scan)
        assertThat(Printed("", "", page, page, page).whySilent()).isNull()
        assertThat(Printed(null, null).whySilent()).isEqualTo(WhySilent.Pictures)
    }

    @Test
    fun `a book with nothing on its pages is no error`() {
        assertThat(read("", "\n \n").chapters).isEmpty()
        assertThat(read().chapters).isEmpty()
    }

    @Test
    fun `short ends of paragraphs are read, though they come back now and then`() {
        val pages = List(90) { page ->
            when (page % 30) {
                10 -> "It snowed on day ${"x".repeat(page)} of it all.\nEverybody stood still, and he looked at"
                11 -> "him.\nThen came morning ${"y".repeat(page)}.\nNobody spoke about it for the rest of the day."
                else -> "On this page ${"z".repeat(page)} there is something else.\nAnd here too ${"w".repeat(page)}."
            }
        }
        assertThat(said(*pages.toTypedArray()).count { it.endsWith("looked at him.") }).isEqualTo(3)
    }

    @Test
    fun `the name of a chapter with the number of the page is no new chapter`() {
        val pages = listOf("Chapter 1. The Road", "Chapter 2. The Town").flatMap { chapter ->
            listOf(chapter + "\nIt began here, in $chapter.") + Animals.mapIndexed { page, animal ->
                "$chapter ${page + 13}\nThe $animal was asleep in the street."
            }
        }
        val text = read(*pages.toTypedArray())
        assertThat(text.chapters.map { it.title })
            .containsExactly("Chapter 1. The Road", "Chapter 2. The Town").inOrder()
        assertThat(text.chapters.flatMap { it.sentences }.map { it.text }).doesNotContain("Chapter 1. The Road 13")
    }

    @Test
    fun `a list of chapters takes no chapter its name`() {
        val chapters = List(5) { "Chapter ${it + 1}. The Road" }
        val list = chapters.withIndex().joinToString("\n") { (at, name) -> "$name ${at * 5 + 3}" }
        val pages = listOf(list) + chapters.flatMap { chapter ->
            Animals.mapIndexed { page, animal -> "$chapter\nThe $animal was asleep in the street.\n${page + 3}" }
        }
        assertThat(read(*pages.toTypedArray()).chapters.map { it.title }).containsAtLeastElementsIn(chapters).inOrder()
    }

    @Test
    fun `a picture book has a line on each page, and a library's stamp is no text`() {
        val lines = Animals.map { "The $it sat on the mat." }
        assertThat(Printed(*lines.toTypedArray()).whySilent()).isNull()
        assertThat(Printed(*Array(20) { "Scanned by the library, $it" }).whySilent()).isEqualTo(WhySilent.Scan)
    }

    @Test
    fun `the number of a chapter at the end of its name isn't that of the page`() {
        val names = List(4) { "Part One. Chapter ${it + 1}" }
        val pages = names.flatMap { name -> Animals.map { "$name\nThe $it was asleep in the street." } }
        assertThat(read(*pages.toTypedArray()).chapters.map { it.title }).containsExactlyElementsIn(names).inOrder()
    }

    @Test
    fun `a prologue has no number, so one behind it is that of the page`() {
        listOf("Part One. Prologue", "Prologue", "Epilogue.", "Часть первая. Пролог —").forEach { name ->
            val pages = Animals.mapIndexed { index, animal -> "$name ${index + 7}\nThe $animal was asleep." }
            assertThat(read(*pages.toTypedArray()).chapters).hasSize(1)
        }
    }
}
