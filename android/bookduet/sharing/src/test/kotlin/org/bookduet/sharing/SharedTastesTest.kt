package org.bookduet.sharing

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.bookduet.server.ReadersTaste
import org.bookduet.server.SharedTaste
import org.bookduet.server.TasteSent.Named
import org.bookduet.store.Setting
import org.bookduet.store.Taste
import org.bookduet.store.TasteKind
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SharedTastesTest : WithWebsite() {

    private val tastes = phone.database.tastes()
    private val settings = phone.database.settings()

    private suspend fun like(name: String, liked: Boolean = true) = tastes.put(Taste(0, TasteKind.Genre, name, liked))

    private suspend fun here() = tastes.all().first().associate { it.name to it.liked }

    private suspend fun setting(name: String) = settings.all().first().find { it.name == name }?.value

    private fun genre(name: String) = Named("Genre", name)

    @Test
    fun `both have what either said, when they meet`() = runBlocking<Unit> {
        like("Fantasy")
        like("Horror", liked = false)
        settings.put(Setting(ReadersTaste.Popular, "0"))
        val zombies = Named("Theme", "zombies")
        website.taste = SharedTaste("Quiet ones", listOf(genre("Science"), genre("Horror")), listOf(zombies), 3)
        settle()
        assertThat(here()).containsExactly("Fantasy", true, "Horror", false, "Science", true, "zombies", false)
        assertThat(setting(ReadersTaste.Words)).isEqualTo("Quiet ones")
        assertThat(website.taste.likes).containsExactly(genre("Fantasy"), genre("Science"))
        assertThat(website.taste.never).containsExactly(genre("Horror"), zombies)
        assertThat(website.taste.popular to setting(ReadersTaste.Popular)).isEqualTo(0 to "0")
    }

    @Test
    fun `a change goes to the other side, also when it is taken back`() = runBlocking<Unit> {
        like("Fantasy")
        like("Science")
        settings.put(Setting(ReadersTaste.Words, "Quiet ones"))
        settle()
        website.taste = website.taste.copy(words = "", likes = listOf(genre("Science"), genre("Travel")), popular = 1)
        assertThat(share()).isEmpty()
        assertThat(here().keys).containsExactly("Science", "Travel")
        assertThat(setting(ReadersTaste.Words) to setting(ReadersTaste.Popular)).isEqualTo(null to "1")

        tastes.delete(TasteKind.Genre, "Science")
        like("Travel", liked = false)
        settings.delete(ReadersTaste.Popular)
        assertThat(share()).containsExactly("say")
        assertThat(website.taste).isEqualTo(SharedTaste("", emptyList(), listOf(genre("Travel")), 2))
        settle()
    }

    @Test
    fun `leaves out what no server takes, and keeps what only a newer website knows`() = runBlocking<Unit> {
        like("x".repeat(301))
        website.taste = website.taste.copy(likes = listOf(Named("Mood", "calm")))
        settle()
        like("Fantasy")
        val _ = share()
        assertThat(here()).hasSize(2)
        assertThat(website.taste.likes).containsExactly(genre("Fantasy"), Named("Mood", "calm"))
    }
}
