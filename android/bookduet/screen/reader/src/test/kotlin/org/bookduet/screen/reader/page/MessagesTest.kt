package org.bookduet.screen.reader.page

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MessagesTest {

    @Test
    fun `text of a book can't leave the string it is handed over in`() {
        val script = scriptOf(ToPage.Search(1, "\"</script>\u2028'"))
        assertThat(script).startsWith("window.lirelle.receive(\"")
        assertThat(script).doesNotContain("</script>")
        assertThat(script).doesNotContain("\u2028")
        assertThat(script).contains("""\"type\":\"search\"""")
    }

    @Test
    fun `our own messages go to our own part of the page`() {
        assertThat(scriptOf(ToPage.Measure)).isEqualTo("""window.duet.receive("{\"type\":\"measure\"}")""")
    }

    @Test
    fun `the page is understood, with more than this app needs in what it says`() {
        val said = """{"type":"relocated","cfi":"epubcfi(/6/2)","fraction":0.5,"sectionIndex":1,"new":{"a":1}}"""
        assertThat(fromPage(said)).isEqualTo(FromPage.Moved("epubcfi(/6/2)", 0.5, 1))
        assertThat(fromPage("""{"type":"pastEnd"}""")).isEqualTo(FromPage.PastEnd)
    }

    @Test
    fun `what isn't one of ours is nothing`() {
        listOf("", "{}", "[]", """{"type":"unheard of"}""", """{"type":"tap"}""").forEach {
            assertThat(fromPage(it)).isNull()
        }
    }
}
