package org.bookduet.screen.connect

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import java.lang.reflect.Proxy
import org.bookduet.library.ShopSite
import org.bookduet.library.history.HistoryProblem
import org.bookduet.library.history.SignIn
import org.bookduet.ratings.PhoneSites
import org.bookduet.ratings.RatingSite
import org.bookduet.screen.connect.AccountView.Step
import org.bookduet.screen.connect.AccountView.Use
import org.bookduet.screen.connect.ServerSources.View
import org.bookduet.server.InfoSource
import org.bookduet.server.InfoSource.Kind
import org.bookduet.server.Library as Whole
import org.bookduet.sources.FreeLibraries.Library
import org.bookduet.sources.SourceKind.Group
import org.bookduet.testing.checkPictures
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Where scores, shops and free books come from. */
@RunWith(RobolectricTestRunner::class)
class ScorePicturesTest {

    private val goodreads = InfoSource("goodreads", "Goodreads", Kind.Ratings, on = false, unofficial = true)
    private val amazon = InfoSource("amazon-shop", "Amazon and Audible", Kind.Shop, on = true)
    private val litres = InfoSource("litres-shop", "Литрес", Kind.Shop, on = true, countries = listOf("RU"))
    private val signIn = Step.Waiting(SignIn.Code("KXPD-42", "https://hardcover.app/link", "", "", 900, 5))

    @Composable
    private fun Account(view: AccountView) = AccountScreen(view, nothing(), {}, {}, {})

    @Test
    fun account() = checkPictures("account") { Account(AccountView(R.string.browser, signIn, Use.Possible)) }

    @Test
    fun accountIn() = checkPictures("account-in") {
        val empty = Step.SignedIn(problem = HistoryProblem.Empty())
        Account(AccountView(R.string.browser, empty, Use.RatingsOff, rate = true))
    }

    @Test
    fun accountUnknown() = checkPictures("account-unknown") { Account(AccountView(R.string.browser, Step.Unknown)) }

    @Test
    fun accountFailed() = checkPictures("account-failed") {
        Account(AccountView(R.string.browser, Step.Failed(null), Use.ServerSilent))
    }

    @Test
    fun ratings() = checkPictures("ratings") {
        val all = listOf(
            InfoSource("openlibrary", "Open Library", Kind.Ratings, on = true),
            InfoSource("hardcover", "Hardcover", Kind.Ratings, on = true, needsLogin = true, signedIn = true),
            InfoSource("times", "New York Times", Kind.Ratings, on = true, needsLogin = true),
            goodreads,
            InfoSource("audible", "Audible", Kind.Ratings, on = true, unofficial = true, narration = true),
            InfoSource("yandex", "Яндекс Книги", Kind.Ratings, on = false, unofficial = true, reactionsOnly = true)
        )
        val view = RatingSources.View(true, View.Known(all), library = Whole(true, 40_000, 155_212, 6))
        RatingsScreen(view, emptyMap(), nothing(), {}, {})
    }

    @Test
    fun wholeLibrary() = checkPictures("whole-library") {
        val states = listOf(
            Whole(on = false, done = 40_000, all = 155_212, daysLeft = 6),
            Whole(on = true, done = 150_000, all = 155_212, daysLeft = 1),
            Whole(on = true, done = 155_212, all = 155_212, daysLeft = 0)
        )
        Column { states.forEach { RateLibrary(it) {} } }
    }

    private fun site(name: String, about: Int, isReady: Boolean = true) = PhoneSites.Turned(
        object : RatingSite by nothing() {
            override val id = name
            override val name = name
            override val about = about
        },
        isOn = true,
        isReady
    )

    private val alone = listOf(
        site("Open Library", R.string.adds_library),
        site("Hardcover", R.string.free_account, isReady = false),
        site("Another", R.string.free_account, isReady = false)
    )

    @Test
    fun ratingsAlone() = checkPictures("ratings-alone") {
        RatingsScreen(RatingSources.View(true, View.NoServer, alone), mapOf("Hardcover" to true), nothing(), {}, {})
    }

    @Test
    fun ratingsOff() = checkPictures("ratings-off") {
        RatingsScreen(RatingSources.View(false, View.NoServer, alone), emptyMap(), nothing(), {}, {})
    }

    @Test
    fun ratingsNoAnswer() = checkPictures("ratings-no-answer") {
        RatingsScreen(RatingSources.View(true, View.NoAnswer), emptyMap(), nothing(), {}, {})
    }

    @Test
    fun serverAdds() = checkPictures("server-adds") { ServerAddsScreen({}, {}, {}) }

    @Test
    fun turnOn() = checkPictures("turn-on") {
        Column { TurnOn(goodreads, {}, {}) }
    }

    @Test
    fun turnOnWithKey() = checkPictures("turn-on-key") {
        Column { TurnOn(goodreads.copy(name = "New York Times", unofficial = false, needsLogin = true), {}, {}) }
    }

    @Test
    fun shops() = checkPictures("shops") {
        val shops = listOf(
            ShopsView.Shop("kobo", "Kobo", true, emptyList()),
            ShopsView.Shop("librofm", "Libro.fm", false, emptyList()),
            ShopsView.Shop("litres-shop", "Литрес", true, listOf("RU"))
        )
        ShopsScreen(ShopsView("GB", free, shops, View.Known(emptyList())), { _, _ -> }, {}, {}, {})
    }

    @Test
    fun shopsAlone() = checkPictures("shops-alone") {
        ShopsScreen(ShopsView("RU", free, emptyList(), View.NoServer), { _, _ -> }, {}, {}, {})
    }

    @Test
    fun shop() = checkPictures("shop") {
        val places = listOf(
            ShopView.Place("amazon", "GB", ShopSite.Amazon),
            ShopView.Place("audible", "DE", ShopSite.Audible)
        )
        ShopScreen(ShopView(amazon, View.Asking, "GB", places, hasRatings = true), nothing(), {}, {})
    }

    @Test
    fun shopOfOneCountry() = checkPictures("shop-one-country") {
        ShopScreen(ShopView(litres, View.Asking, "GB", listOf(ShopView.Place("l", "RU"))), nothing(), {}, {})
    }

    private val free = listOf(
        Library(FormKind("gutenberg", R.string.browser, group = Group.Free), on = true),
        Library(FormKind("librivox", R.string.header, group = Group.Free), on = false)
    )

    /** What a screen can do, when no one does it. */
    private inline fun <reified T> nothing(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, _, _ -> } as T
}
