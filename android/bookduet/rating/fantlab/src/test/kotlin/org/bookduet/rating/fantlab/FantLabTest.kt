package org.bookduet.rating.fantlab

import com.google.common.truth.Truth.assertThat
import java.net.URLDecoder
import okhttp3.OkHttpClient
import org.bookduet.testing.RatingSiteTest
import org.junit.Test

class FantLabTest : RatingSiteTest() {
    override fun site(http: OkHttpClient) = FantLab(http)

    override fun knowsNothing() = answers()

    private fun answers(vararg works: String) =
        server.answer("GET /api.fantlab.ru/search-works", works.joinToString(",", "[", "]"))

    // Made up, in the shape of api.fantlab.ru, whose numbers come as text now and then.
    private val review = """{"work_id":10,"rusname":"Пятое королевство","all_autor_rusname":"Джон Грин",""" +
        """"name_eng":"review","midmark_by_weight":[1.0],"markcount":99999}"""
    private val kingdom = """{"work_id":"11","rusname":"Пятое королевство","name":"The Fifth Kingdom",""" +
        """"altname":"Королевство пять; Пятый престол","all_autor_rusname":"Джон Грин",""" +
        """"all_autor_name":"John Green","name_eng":"novel","midmark_by_weight":["8.12"],"markcount":"940"}"""

    @Test
    fun `a book is known by any of its names, and a review isn't the book`() {
        answers(review, kingdom)
        listOf("The Fifth Kingdom" to "John Green", "Пятое королевство" to "Грин Джон", "Пятый престол" to "Джон Грин")
            .forEach { (title, author) ->
                val found = find(title, author)!!
                assertThat(found.value to found.ratings).isEqualTo(8.12 to 940)
                assertThat(found.address).isEqualTo("https://fantlab.ru/work11")
            }
        assertThat(URLDecoder.decode(server.asked.last(), "UTF-8")).contains("q=Пятый престол Джон Грин&")
    }

    @Test
    fun `another book of the author isn't it`() {
        answers(kingdom)
        assertThat(find("The Sixth Kingdom", "John Green")).isNull()
    }

    @Test
    fun `a book nobody rated is there without ratings`() {
        answers("""{"work_id":12,"name":"Emma","all_autor_name":"Jane Austen","name_eng":"novel","markcount":null}""")
        assertThat(find("Emma", "Jane Austen")?.ratings).isEqualTo(0)
    }
}
