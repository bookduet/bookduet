package org.bookduet.source.librivox

import com.google.common.truth.Truth.assertThat
import java.net.URLDecoder
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.bookduet.sources.Genre
import org.bookduet.sources.Opened
import org.bookduet.sources.SourceProblem
import org.bookduet.testing.FreeLibraryTest
import org.junit.Assert.assertThrows
import org.junit.Test

class LibriVoxTest : FreeLibraryTest() {
    override val library = library(http)

    override fun library(http: OkHttpClient) = LibriVox(http)

    override fun answers() = server.answer(Search, recorded("white-fang.json"))

    private val question get() = URLDecoder.decode(server.asked.last(), "UTF-8")

    @Test
    fun `each recording says who reads and how long it is`() {
        answers()
        val (first, second) = find("white fang")
        assertThat(listOf(first, second).map { "${it.title}, ${it.author}, ${it.language}" }.toSet())
            .containsExactly("White Fang, Jack London, en")
        assertThat(second.files.single().narrator).isEqualTo("Mark F. Smith")
        assertThat(second.about).startsWith("When White Fang is birthed in a cave")
        assertThat(second.about).doesNotContain("For further information")
        assertThat(second.minutes).isEqualTo(7 * 60 + 43)
        assertThat(first.minutes).isEqualTo(8 * 60 + 28)
        assertThat(second.cover).isEqualTo("https://archive.org/services/img/whitefang2_1010_librivox")
        assertThat(question).contains("(title:white OR creator:white) AND (title:fang OR creator:fang)")
    }

    @Test
    fun `the most heard come first, without its pages that are no books`() {
        server.answer(Search, recorded("first.json"))
        val found = find("", "en")
        assertThat(found.map { it.title })
            .containsExactly("The Art of War", "Alice's Adventures in Wonderland", "Moby Dick").inOrder()
        assertThat(found.first().files.single().narrator).isEqualTo("Moira Fogarty")
        assertThat(question).contains("language:(eng OR ")
        assertThat(question).contains("sort[]=downloads desc")
    }

    @Test
    fun `books of a genre are asked for by what listeners call it`() {
        answers()
        assertThat(runBlocking { library.ofGenre(Genre.ScienceFiction, "en", null, 30) }).isNotEmpty()
        assertThat(question).contains("""subject:("science fiction" OR "sci fi" OR """)
        assertThat(question).contains("language:(eng OR ")
        assertThat(question).contains("sort[]=downloads desc")
        assertThat(runBlocking { library.ofGenre(Genre.Fantasy, null, audio = false, 30) }).isEmpty()
        assertThat(server.asked).hasSize(1)
    }

    @Test
    fun `a book that isn't to be heard isn't looked for`() {
        assertThat(find("white fang", audio = false)).isEmpty()
        assertThat(server.asked).isEmpty()
    }

    @Test
    fun `Russian recordings are found by the names a Russian knows them by`() {
        server.answer(Search, recorded("russian.json"))
        val names = find("", "ru").associate { it.title to it.author }
        assertThat(names).containsAtLeast(
            "Белые ночи",
            "Фёдор Достоевский",
            "Горе от ума",
            "Александр Грибоедов",
            "Евгений Онегин",
            "Александр Пушкин",
            "Народные русские сказки, Выпуск 1",
            "Александр Афанасьев",
            "Обрыв",
            "Иван Гончаров",
            "Сквозь литературу",
            "Борис Эйхенбаум",
            "Детство",
            "Лев Толстой"
        )
        assertThat(find("достоевский ночи").single().title).isEqualTo("Белые ночи")
        assertThat(find("dostoevsky", "ru").single().title).isEqualTo("Белые ночи")
        // There are few enough to ask for all of them once.
        assertThat(server.asked).hasSize(1)
    }

    @Test
    fun `it opens chapter by chapter, and says how large it is`() {
        answers()
        server.answer("GET /archive.org/metadata/white_fang_librivox", recorded("files.json"))
        val book = runBlocking { library.details(find("white fang").first()) }
        assertThat(book.files.single().bytes).isEqualTo(8_917_704L + 11_871_839)
        val parts = (open(book) as Opened.Parts).parts
        assertThat(parts.map { it.title }).containsExactly("Part 1, Chap. 1", "Part 1, Chap. 2").inOrder()
        assertThat(parts.map { it.millis }).containsExactly(1_114_000L, 1_483_000L).inOrder()
        assertThat("${(parts.first().from as Opened.There).address}")
            .isEqualTo("https://archive.org/download/white_fang_librivox/fang_p01_ch01_london_64kb.mp3")
    }

    @Test
    fun `a recording that was taken away is gone`() {
        answers()
        server.answer("GET /archive.org/metadata/", "{}")
        assertThrows(SourceProblem.NotFound::class.java) { open(find("white fang").first()) }
    }

    private companion object {
        const val Search = "GET /archive.org/advancedsearch.php"
    }
}
