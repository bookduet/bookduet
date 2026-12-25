package org.bookduet.player.text

import com.google.common.truth.Truth.assertThat
import java.util.Locale
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class Fb2Test {

    private fun read(bodies: String, language: Locale? = null) = Fb2(language).read(
        """<?xml version="1.0" encoding="UTF-8"?>
        <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0" xmlns:l="http://www.w3.org/1999/xlink">
        <description><title-info><lang>ru</lang></title-info></description>$bodies
        <binary id="a.png" content-type="image/png">AAAA</binary></FictionBook>
        """.byteInputStream()
    )

    private fun BookText.said() = chapters.map { chapter -> chapter.sentences.map { it.text } }

    @Test
    fun `sections with titles are chapters`() {
        val text = read(
            "<body><section><title><p>Глава 1</p></title><p>Велик был год. И страшен.</p></section>" +
                "<section><title><p>Глава 2</p></title><p>Мело.</p></section></body>"
        )

        assertThat(text.language).isEqualTo(Locale.forLanguageTag("ru"))
        assertThat(text.chapters.map { it.title }).containsExactly("Глава 1", "Глава 2").inOrder()
        assertThat(text.said())
            .containsExactly(listOf("Глава 1", "Велик был год.", "И страшен."), listOf("Глава 2", "Мело.")).inOrder()
    }

    @Test
    fun `a language in three letters is the same as in two`() {
        val book = "<FictionBook><title-info><lang>rus</lang></title-info><body><p>Раз.</p></body></FictionBook>"
        assertThat(Fb2(null).read(book.byteInputStream()).language).isEqualTo(Locale.forLanguageTag("ru"))
    }

    @Test
    fun `a sentence knows its place as the page writes it`() {
        val section = "<section><p>Раз. <emphasis>Два</emphasis> три.</p></section>"
        val said = read("<body>$section$section</body>").chapters.single().sentences

        // The body of the page, the section in it, its paragraph, the text and the letter.
        assertThat(said[0].at).isEqualTo("epubcfi(/6/2!/4/2/2/1:0)")
        assertThat(said[0].range).isEqualTo("epubcfi(/6/2!/4,/2/2/1:0,/2/2/1:4)")
        assertThat(said[1].text).isEqualTo("Два три.")
        assertThat(said[1].at).isEqualTo("epubcfi(/6/2!/4/2/2/2/1:0)")
        assertThat(said[1].range).isEqualTo("epubcfi(/6/2!/4,/2/2/2/1:0,/2/2/3:5)")
        assertThat(said[2].at).isEqualTo("epubcfi(/6/4!/4/2/2/1:0)")
    }

    @Test
    fun `marks and lists of notes aren't read`() {
        val text = read(
            "<body><section><p>Слово<a type=\"note\" l:href=\"#n1\">[1]</a> и дело.</p></section></body>" +
                "<body name=\"notes\"><section><p>Примечание.</p></section></body>"
        )

        assertThat(text.said()).containsExactly(listOf("Слово и дело."))
    }

    @Test
    fun `a title above another belongs to the first chapter in it`() {
        val text = read(
            "<body><title><p>Часть первая</p></title>" +
                "<section><title><p>Глава 1</p></title><p>Мело.</p></section></body>"
        )

        assertThat(text.chapters.single().title).isEqualTo("Глава 1")
        assertThat(text.said().single()).containsExactly("Часть первая", "Глава 1", "Мело.").inOrder()
    }

    @Test
    fun `lines of a poem are read one by one`() {
        val text = read(
            "<body><section><poem><stanza><v>Мело, мело</v><v>Во все пределы</v></stanza></poem></section></body>"
        )

        assertThat(text.said().single()).containsExactly("Мело, мело", "Во все пределы").inOrder()
        // The section, the poem and the stanza, then a line break between the texts.
        assertThat(text.chapters.single().sentences[1].at).isEqualTo("epubcfi(/6/2!/4/2/2/2/3:0)")
    }

    @Test
    fun `a file cut short is read as far as it goes`() {
        val text = Fb2(null).read("<FictionBook><body><section><p>Одно.</p><p>Друг".byteInputStream())

        assertThat(text.said().single().first()).isEqualTo("Одно.")
    }

    @Test
    fun `a very long sentence is said in pieces`() {
        val long = List(100) { "слово$it" }.joinToString(", ") + "."
        val said = read("<body><section><p>$long</p></section></body>").said().single()

        assertThat(said.size).isGreaterThan(2)
        assertThat(said.all { it.length <= 400 }).isTrue()
        assertThat(said.joinToString(" ")).isEqualTo(long)
    }
}
