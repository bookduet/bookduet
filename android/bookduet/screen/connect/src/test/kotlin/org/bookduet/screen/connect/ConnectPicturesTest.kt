package org.bookduet.screen.connect

import androidx.compose.foundation.text.input.TextFieldState
import java.lang.reflect.Proxy
import org.bookduet.sources.Libraries.Library
import org.bookduet.sources.SourceKind.ConnectionDetails
import org.bookduet.sources.SourceKind.Way
import org.bookduet.sources.SourceProblem
import org.bookduet.store.Connected
import org.bookduet.store.Copy
import org.bookduet.store.CopyOfWork
import org.bookduet.store.Saving
import org.bookduet.store.SavingState
import org.bookduet.store.Work
import org.bookduet.testing.checkPictures
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ConnectPicturesTest {

    private val server = FormKind("server", R.string.my_server, ways = listOf(Way.Password, Way.Browser))
    private val other = FormKind("other", R.string.this_phone, place = 1, ways = Way.entries)
    private val kinds = setOf(server, other)
    private val home = Connected(
        "home",
        "server",
        "Home server",
        "https://home.example:8444/books",
        "reader",
        addedAt = 0,
        checkedAt =
            Now - 120_000
    )

    @Test
    fun sources() = checkPictures("sources") {
        val away = home.copy(id = "away", name = "Дача", problem = "no answer")
        val servers = listOf(
            home to 189,
            away to 12
        ).map { (source, books) -> SourcesView.Server(source, server, books) }
        SourcesScreen(SourcesView(2, 214, servers, shops = 8, ratings = 3), {}, {})
    }

    @Test
    fun add() = checkPictures("add") { AddSourceScreen(kinds, {}, {}) }

    @Test
    fun form() = checkPictures("form") {
        SignInScreen(
            Form(
                server,
                listOf(server),
                Way.Password,
                "home.example:8444/books",
                user = "reader",
                password = TextFieldState("secret")
            ),
            kinds,
            nothing(),
            {}
        )
    }

    @Test
    fun ways() = checkPictures("ways") {
        SignInScreen(Form(other, listOf(other), Way.ApiKey, "http://192.168.1.20:8080"), kinds, nothing(), {})
    }

    @Test
    fun problem() = checkPictures("problem") {
        val form = Form(
            server,
            listOf(server),
            Way.Password,
            "home.example:8444",
            problem = SourceProblem.OtherServer("other")
        )
        SignInScreen(form, kinds, nothing(), {})
    }

    @Test
    fun details() = checkPictures("details") {
        val details = ConnectionDetails(
            "certificate",
            headers = mapOf("X-Access-Id" to "x"),
            atHome = "http://192.168.1.20:3000"
        )
        DetailsScreen(details, null, nothing(), {})
    }

    @Test
    fun source() = checkPictures("source") {
        val libraries = listOf(Library("1", "Books", 189, true), Library("2", "Children", 340, false))
        SourceScreen(
            SourceView(
                home,
                Now,
                books = 189,
                saved = 4,
                libraries = libraries,
                uses = SourceView.Use.entries.associateWith {
                    true
                }
            ),
            nothing()
        )
    }

    @Test
    fun libraries() = checkPictures("libraries") {
        val all = listOf(Library("1", "Books", 189, true), Library("2", "Детям", 340, false))
        LibrariesScreen(all, null, { _, _ -> }, {}, {}, {})
    }

    @Test
    fun downloads() = checkPictures("downloads") {
        val coming = copy(1, "Белая гвардия", "m4b", 310) to Saving(1, SavingState.Running, 124 * MB, 310 * MB, 0)
        val broken = copy(2, "Ампир «В»", "epub", 1) to Saving(2, SavingState.Failed, askedAt = 0)
        val saved = listOf(copy(3, "Жизнь Пи", "m4b", 402), copy(4, "The Guns of Avalon", "epub", 1))
        DownloadsScreen(DownloadsView(listOf(coming, broken), saved), 48_000 * MB, nothing())
    }

    private fun copy(id: Long, title: String, format: String, size: Int) = CopyOfWork(
        Copy(id, id, "home", "$id", format, size * MB),
        Work(id, title, "Михаил Булгаков", addedAt = 0)
    )

    /** What a screen can do, when no one does it. */
    private inline fun <reified T> nothing(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, _, _ -> } as T

    private companion object {
        const val Now = 1_800_000_000_000
        const val MB = 1_000_000L
    }
}
