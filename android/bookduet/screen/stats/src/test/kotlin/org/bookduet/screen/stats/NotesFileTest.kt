package org.bookduet.screen.stats

import com.google.common.truth.Truth.assertThat
import java.time.LocalDate
import org.junit.Test

class NotesFileTest {

    private val quote = NoteLine(
        "Emma", "Jane Austen", "Handsome, clever,\nand \"rich\"", true, "So *true*", "Chapter 1", 3,
        LocalDate.of(2026, 12, 24), "24 December 2026"
    )
    private val bookmark = NoteLine(
        "Жизнь Пи", "", "Bookmark at 5:12:40", false, null, null, null, LocalDate.of(2026, 1, 2), "2 January 2026"
    )

    @Test
    fun `as text`() = assertThat(NotesFormat.Plain.write(listOf(quote, bookmark))).isEqualTo(
        """
        Emma
        Jane Austen

        “Handsome, clever,
        and "rich"”
        So *true*
        Chapter 1, 24 December 2026


        Жизнь Пи

        Bookmark at 5:12:40
        2 January 2026

        """.trimIndent()
    )

    @Test
    fun `as Markdown, where nothing in a book is taken for Markdown`() {
        assertThat(NotesFormat.Markdown.write(listOf(quote, bookmark))).isEqualTo(
            """
            # Emma

            Jane Austen

            > Handsome, clever,
            > and "rich"

            So \*true\*

            *Chapter 1, 24 December 2026*


            # Жизнь Пи

            **Bookmark at 5:12:40**

            *2 January 2026*

            """.trimIndent()
        )
        val tricky = quote.copy(text = "- no list\n1. nor this\n# or a title <b> [a](b) 3.5", note = null)
        assertThat(NotesFormat.Markdown.write(listOf(tricky)))
            .contains("> \\- no list\n> 1\\. nor this\n> \\# or a title \\<b\\> \\[a\\](b) 3.5\n")
    }

    @Test
    fun `as a table, with commas, quotes and lines kept in their cells`() {
        assertThat(NotesFormat.Csv.write(listOf(quote, bookmark))).isEqualTo(
            "Highlight,Title,Author,Note,Location,Date\r\n" +
                "\"Handsome, clever,\nand \"\"rich\"\"\",Emma,Jane Austen,So *true*,3,2026-12-24\r\n" +
                "Bookmark at 5:12:40,Жизнь Пи,,,,2026-01-02\r\n"
        )
    }

    @Test
    fun `a title becomes a name that any phone or computer takes`() {
        assertThat(NotesFormat.Markdown.fileName("Notes from \"What?\" / a:b")).isEqualTo("Notes from What a b.md")
        assertThat(NotesFormat.Csv.fileName("x".repeat(300))).hasLength(84)
    }
}
