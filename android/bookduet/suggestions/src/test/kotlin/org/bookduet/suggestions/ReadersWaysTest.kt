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
    fun `languages are those of their books and of the phone`() = runTest {
        RuntimeEnvironment.setQualifiers("en-rGB")
        phone.database.books().add("s", listOf(found("Пи", "Мартел").copy(language = "ru")), 1)
        assertThat(phone.ways.languages.first()).containsExactly("ru", "en").inOrder()
    }
}
