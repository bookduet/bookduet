package org.bookduet.library.history

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.nio.charset.Charset
import org.junit.Assert.assertThrows
import org.junit.Test

class CsvTest {

    private fun sheet(text: String, encoding: Charset = Charsets.UTF_8) =
        text.toByteArray(encoding).inputStream().sheet()!!

    private fun rows(text: String) = sheet(text).let { sheet ->
        sheet.rows.map { row -> sheet.columns.indices.map { row[it] } }.toList()
    }

    @Test
    fun `cells may hold separators, lines and quotes`() {
        assertThat(rows("Title,Note\r\n\"War, and Peace\",\"one\ntwo \"\"three\"\"\"\r\nEmma,\r\n"))
            .containsExactly(listOf("War, and Peace", "one\ntwo \"three\""), listOf("Emma", "")).inOrder()
    }

    @Test
    fun `the separator is found`() {
        listOf(",", ";", "\t", "|").forEach {
            val text = "Title${it}Author\nЧайка${it}Чехов\nEmma${it}Austen\n"
            assertWithMessage(it).that(sheet(text).columns).containsExactly("Title", "Author").inOrder()
        }
        assertThat(sheet("Title;Stars\nWar, and Peace;4,5\nOne, Two, Three;3,5").columns).hasSize(2)
        assertThat(rows("sep=;\nTitle;Author\nEmma;Austen, Jane")).containsExactly(listOf("Emma", "Austen, Jane"))
    }

    @Test
    fun `every encoding a Russian or a French Excel writes is read`() {
        val russian = "Название;Автор\nБелая гвардия;Михаил Булгаков\nЁлка;Чехов"
        listOf("UTF-8", "windows-1251", "KOI8-R", "IBM866", "UTF-16", "UTF-16LE", "UTF-16BE").forEach {
            val row = sheet(russian, Charset.forName(it)).rows.first()
            assertWithMessage(it).that(row["Автор"]).isEqualTo("Михаил Булгаков")
        }
        assertThat(sheet("\uFEFFНазвание;Автор\nЧайка;Чехов").has("Название", "автор")).isTrue()
        val french = sheet("Titre;Auteur\nÀ la recherche du temps perdu;Proust\nLe père Goriot;Balzac", windows)
        assertThat(french.rows.map { it["Titre"] }.toList())
            .containsExactly("À la recherche du temps perdu", "Le père Goriot").inOrder()
    }

    private val windows = Charset.forName("windows-1252")

    @Test
    fun `broken rows don't spoil the others`() {
        val rows = rows(
            "Title,Author,Stars\nEmma\n\n,,\nA,B,3,4,5\nThe \"Good\" Soldier,Ford,4\n\"The \"Good\" Soldier\",Ford,5\n"
        )
        assertThat(rows).containsExactly(
            listOf("Emma", "", ""),
            listOf("A", "B", "3"),
            listOf("The \"Good\" Soldier", "Ford", "4"),
            listOf("The \"Good\" Soldier", "Ford", "5")
        ).inOrder()
    }

    @Test
    fun `what Excel leaves behind goes`() {
        val rows = rows(
            "My books\n\nTitle,ISBN,Date,,\nEmma,\"=\"\"9780141439587\"\"\",#N/A,,\n\u00A0Чайка ,=\"\",NULL,,\n"
        )
        assertThat(rows).containsExactly(listOf("Emma", "9780141439587", ""), listOf("Чайка", "", "")).inOrder()
    }

    @Test
    fun `a picture or an empty file is no table`() {
        assertThat(ByteArray(100).inputStream().sheet()).isNull()
        assertThat("".byteInputStream().sheet()).isNull()
        assertThat("\n\n".byteInputStream().sheet()).isNull()
    }

    @Test
    fun `a cell without an end doesn't fill the memory, nor do endless rows`() {
        val long = sheet("Title,Author\n\"" + "x".repeat(5_000_000))
        assertThat(long.rows.first()["Title"].length).isLessThan(100_000)
        assertThrows(HistoryProblem.Damaged::class.java) { long.rows.count() }
        val endless = object : java.io.InputStream() {
            var at = 0
            override fun read(): Int = "ab,c\n"[at++ % 5].code
        }
        assertThrows(HistoryProblem.TooLarge::class.java) { endless.sheet()!!.rows.count() }
    }
}
