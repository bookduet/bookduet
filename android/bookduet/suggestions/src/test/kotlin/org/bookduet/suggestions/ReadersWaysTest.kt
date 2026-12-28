package org.bookduet.suggestions

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.bookduet.store.Taste
import org.bookduet.store.TasteKind
import org.bookduet.testing.suggesting.TestPhone
import org.bookduet.testing.suggesting.found
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class ReadersWaysTest {

    private val phone = TestPhone()

    @After
    fun close() = phone.database.close()

    private suspend fun says(genre: String, liked: Boolean) =
        phone.database.tastes().put(Taste(kind = TasteKind.Genre, name = genre, liked = liked))

    @Test
    fun `genres are what they like, then what they read, and never what they don't`() = runTest {
        phone.own("One", "Two", genre = "Sea")
        phone.own("Three", genre = "Horror")
        listOf("One", "Two", "Three").forEach { phone.finish(it) }
        says("Fantasy", liked = true)
        says("horror", liked = false)
        assertThat(phone.ways.genres.first()).containsExactly("Fantasy", "Sea").inOrder()
    }

    @Test
    fun `a genre is there once, whatever it is called, and none of a kind they don't like`() = runTest {
        phone.own("One", "Two", genre = "det_classic")
        phone.own("Three", genre = "sf_space")
        listOf("One", "Two", "Three").forEach { phone.finish(it) }
        says("Детектив", liked = true)
        assertThat(phone.ways.genres.first()).containsExactly("Детектив", "Classics", "Science fiction").inOrder()
        says("Science fiction", liked = false)
        assertThat(phone.ways.genres.first()).containsExactly("Детектив", "Classics").inOrder()
    }

    @Test
    fun `who likes books for teenagers doesn't look for those for children`() = runTest {
        says("Young adult", liked = true)
        assertThat(phone.ways.children.first()).isFalse()
        says("Children's and Young Adult", liked = true)
        assertThat(phone.ways.children.first()).isTrue()
    }

    @Test
    fun `who reads books for teenagers most, and some for children, reads both`() = runTest {
        phone.own("One", "Two", genre = "Young Adult Fiction")
        listOf("One", "Two").forEach { phone.finish(it) }
        assertThat(phone.ways.children.first()).isFalse()
        phone.own("Three", genre = "Children's books")
        phone.finish("Three")
        assertThat(phone.ways.children.first()).isTrue()
    }

    @Test
    fun `who has read books for children, but never wants to see them again, is no reader of those`() = runTest {
        phone.own("One", genre = "Picture books")
        phone.finish("One")
        assertThat(phone.ways.children.first()).isTrue()
        says("Children's books", liked = false)
        assertThat(phone.ways.children.first()).isFalse()
        says("Fairy tales", liked = true)
        assertThat(phone.ways.children.first()).isTrue()
    }

    @Test
    fun `one book for children among many others makes nobody a reader of those`() = runTest {
        val genres = listOf("Crime", "Fantasy", "History", "Romance", "Poetry", "Science", "Classics", "Horror")
        genres.forEach { genre ->
            phone.own("$genre 1", "$genre 2", genre = genre)
            listOf(1, 2).forEach { phone.finish("$genre $it") }
        }
        phone.own("Alice", genre = "child_tale")
        phone.finish("Alice")
        assertThat(phone.ways.children.first()).isFalse()
    }

    @Test
    fun `languages are those of their books and of the phone`() = runTest {
        RuntimeEnvironment.setQualifiers("en-rGB")
        phone.database.books().add("s", listOf(found("Пи", "Мартел").copy(language = "ru")), 1)
        assertThat(phone.ways.languages.first()).containsExactly("ru", "en").inOrder()
    }
}
