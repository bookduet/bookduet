package org.bookduet.sharing

import com.google.common.truth.Truth.assertThat
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.bookduet.library.Settings
import org.bookduet.library.SourceChoices
import org.bookduet.sources.SourceProblem
import org.bookduet.store.Taste
import org.bookduet.store.TasteKind
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SharingTest : WithWebsite() {

    @Test
    fun `tells the website what Home looks like, once`() = runBlocking<Unit> {
        assertThat(share()).contains("home")
        assertThat(website.home).containsExactly("Continue", "Week").inOrder()
        settle()
        home.value = listOf("Week")
        assertThat(share()).containsExactly("home")
        assertThat(website.home).containsExactly("Week")
    }

    @Test
    fun `without our server, with an older one or when the reader doesn't want it there is nothing to do`() =
        runBlocking<Unit> {
            website.isThere = false
            assertThat(share()).isEmpty()
            website.isThere = true
            website.problems["now"] = SourceProblem.NotFound()
            assertThat(share()).isEmpty()
            website.problems.clear()
            Settings(phone.database.settings()).set(SourceChoices("home").stats, false)
            assertThat(share()).isEmpty()
            assertThat(website.home).isEmpty()
        }

    @Test
    fun `a server that doesn't answer is asked again later, and goes on where it was`() = runBlocking<Unit> {
        bring(book("Emma"))
        website.problems["opinions"] = SourceProblem.Unreachable("home", 1)
        assertThat(share(isDone = false)).containsAtLeast("begin", "opinions").inOrder()
        website.problems.clear()
        assertThat(share()).containsExactly("opinions", "home")
    }

    @Test
    fun `another reader on the same server is another beginning`() = runBlocking<Unit> {
        phone.database.tastes().put(Taste(0, TasteKind.Genre, "Fantasy", liked = true))
        settle()
        website.reader = "somebody else"
        website.taste = website.taste.copy(likes = emptyList())
        settle()
        // Taken back by nobody.
        assertThat(website.taste.likes).hasSize(1)
    }

    @Test
    fun `what the reader changes goes there by itself, once they rest, or later when nobody answers`() =
        runBlocking<Unit> {
            val scope = CoroutineScope(Dispatchers.Default)
            sharing(scope, pause = 200.milliseconds).start()
            delay(400)
            // What there was before is told when the app opens.
            assertThat(website.asked).isEmpty()
            val tastes = phone.database.tastes()
            tastes.put(Taste(0, TasteKind.Genre, "Fantasy", liked = true))
            tastes.put(Taste(0, TasteKind.Genre, "Horror", liked = false))
            withTimeout(10_000) { while ("home" !in website.asked) delay(20) }
            assertThat(website.asked.count { it == "say" }).isEqualTo(1)
            assertThat(plans).isEqualTo(0)

            website.problems["now"] = SourceProblem.Unreachable("home", 1)
            home.value = listOf("Week")
            withTimeout(10_000) { while (plans == 0) delay(20) }
            scope.cancel()
        }
}
