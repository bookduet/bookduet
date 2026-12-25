package org.bookduet.source.komga

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import kotlinx.serialization.json.JsonArray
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

@ContributesIntoSet(AppScope::class)
@Inject
class KomgaKind(private val http: OkHttpClient, private val connections: Connections) : SourceKind {
    override val id = "komga"
    override val shown = SourceKind.Shown(R.string.komga, R.string.komga_about, Shared.drawable.source_book, place = 4)
    override val signIn = SourceKind.SignIn(
        ways = listOf(Way.Password, Way.ApiKey),
        address = Shared.string.form_server,
        example = "home.example:25600",
        user = Shared.string.form_email,
        action = Shared.string.form_sign_in,
        together = "comics"
    )

    override suspend fun connect(answers: Answers): Connection {
        val address = answers.address.toHttpUrl()
        val kept = when (answers.way) {
            Way.ApiKey -> mapOf(ApiKey to answers.apiKey.orEmpty())
            else -> mapOf(Password to answers.password.orEmpty())
        }
        val me = Web(http, address, loginOf(answers.user, kept)).get<Me>("api/v2/users/me")
        return Connection(address.host, answers.address, me.email, secrets = kept)
    }

    override suspend fun isAt(address: String): Boolean = try {
        // One of the few things it tells before a login: with whom else one can sign in.
        Web(http, address.toHttpUrl()).get<JsonArray>("api/v1/oauth2/providers")
        true
    } catch (_: SourceProblem) {
        false
    }

    override fun open(connected: Connected, secrets: Map<String, String>): Komga {
        val web = Web(http, connected.address.orEmpty().toHttpUrl(), loginOf(connected.user, secrets))
        return Komga(web, connected, connections)
    }

    private fun loginOf(user: String?, kept: Map<String, String>) =
        kept[ApiKey]?.let { KeyLogin("X-API-Key", it) } ?: KeyLogin.basic(user.orEmpty(), kept[Password].orEmpty())

    private companion object {
        const val Password = "password"
        const val ApiKey = "apiKey"
    }
}
