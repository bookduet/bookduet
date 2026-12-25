package org.bookduet.source.kavita

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.bookduet.sources.KeyLogin
import org.bookduet.sources.R as Shared
import org.bookduet.sources.SourceKind
import org.bookduet.sources.SourceKind.Answers
import org.bookduet.sources.SourceKind.Connection
import org.bookduet.sources.SourceKind.Way
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.Web
import org.bookduet.store.Connected
import org.bookduet.store.Connections

/** Signing in with a password gives a key, which is what is kept: it goes with every request and doesn't run out. */
@ContributesIntoSet(AppScope::class)
@Inject
class KavitaKind(private val http: OkHttpClient, private val connections: Connections) : SourceKind {
    override val id = "kavita"
    override val shown = SourceKind.Shown(
        R.string.kavita,
        R.string.kavita_about,
        Shared.drawable.source_book,
        place = 5
    )
    override val signIn = SourceKind.SignIn(
        ways = listOf(Way.Password, Way.ApiKey),
        address = Shared.string.form_server,
        example = "home.example:5000",
        user = Shared.string.form_user,
        action = Shared.string.form_sign_in,
        together = "comics"
    )

    override suspend fun connect(answers: Answers): Connection {
        val address = answers.address.toHttpUrl()
        val key = if (answers.way == Way.ApiKey) {
            answers.apiKey.orEmpty()
        } else {
            val asked = SignIn(answers.user.orEmpty(), answers.password.orEmpty())
            Web(http, address).post<SignIn, Me>("api/Account/login", asked).apiKey.orEmpty()
        }
        val me = web(address, key).get<Me>("api/Account")
        return Connection(address.host, answers.address, me.username, secrets = mapOf(ApiKey to key))
    }

    override suspend fun isAt(address: String): Boolean = try {
        val web = Web(http, address.toHttpUrl())
        web.good(web.ask("GET", "api/Health")).text.trim('"') == "Ok"
    } catch (_: SourceProblem) {
        false
    }

    override fun open(connected: Connected, secrets: Map<String, String>): Kavita =
        Kavita(web(connected.address.orEmpty().toHttpUrl(), secrets[ApiKey].orEmpty()), connected, connections)

    private fun web(address: HttpUrl, key: String) = Web(http, address, KeyLogin("x-api-key", key))

    private companion object {
        const val ApiKey = "apiKey"
    }
}
