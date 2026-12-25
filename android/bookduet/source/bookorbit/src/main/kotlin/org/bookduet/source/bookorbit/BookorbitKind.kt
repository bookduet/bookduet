package org.bookduet.source.bookorbit

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import kotlin.time.Duration.Companion.minutes
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.bookduet.sources.R as Shared
import org.bookduet.sources.Secrets
import org.bookduet.sources.SourceKind
import org.bookduet.sources.SourceKind.Answers
import org.bookduet.sources.SourceKind.Browse
import org.bookduet.sources.SourceKind.Connection
import org.bookduet.sources.SourceKind.Way
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.TokenLogin
import org.bookduet.sources.Tokens
import org.bookduet.sources.Web
import org.bookduet.sources.add
import org.bookduet.sources.at
import org.bookduet.store.Connected
import org.bookduet.store.Connections

@ContributesIntoSet(AppScope::class)
@Inject
class BookorbitKind(
    private val http: OkHttpClient,
    private val connections: Connections,
    private val secrets: Secrets,
    private val context: Context
) : SourceKind {
    override val id = "bookorbit"
    override val shown = SourceKind.Shown(
        R.string.bookorbit,
        R.string.bookorbit_about,
        Shared.drawable.source_library,
        place = 1
    )
    override val signIn = SourceKind.SignIn(
        ways = listOf(Way.Password, Way.Browser),
        address = Shared.string.form_server,
        example = "home.example:8444/books",
        user = Shared.string.form_user_or_email,
        action = Shared.string.form_sign_in
    )

    override suspend fun connect(answers: Answers): Connection {
        val address = answers.address.toHttpUrl()
        val web = web(address)
        web.check()
        val user = when (answers.way) {
            Way.Browser -> OpenId(web).finish(answers.back ?: throw SourceProblem.WrongLogin())
            else -> web.post("auth/login", answers.signIn())
        }
        return Connection(address.host, answers.address, user.user.username, secrets = user.tokens().asSecrets())
    }

    /** The server refuses one with nothing in it as a wrong question, not as a wrong login. */
    private fun Answers.signIn(): SignIn {
        if (user.isNullOrBlank() || password.isNullOrEmpty()) throw SourceProblem.WrongLogin()
        return SignIn(user.orEmpty(), password.orEmpty())
    }

    override suspend fun browse(answers: Answers): Browse {
        val web = web(answers.address.toHttpUrl())
        web.check()
        return OpenId(web).start()
    }

    override suspend fun isAt(address: String): Boolean = try {
        web(address.toHttpUrl()).check()
        true
    } catch (_: SourceProblem) {
        false
    }

    private suspend fun Web.check() {
        if (get<Identity>("server-identity").product != id) throw SourceProblem.OtherServer(null)
    }

    override fun open(connected: Connected, secrets: Map<String, String>): Bookorbit {
        val address = connected.address.orEmpty().toHttpUrl()
        val login = TokenLogin(
            Tokens.of(secrets) ?: Tokens("", null),
            { newer(address, it) },
            { this.secrets.add(connected.id, it.asSecrets()) }
        )
        val patient = http.newBuilder().readTimeout(SpeakingTakes).build()
        val narration = BookorbitNarration(
            Web(patient, address.at(Api), login),
            context.cacheDir.resolve("aloud/${connected.id}")
        )
        return Bookorbit(web(address, login), connected, connections, narration)
    }

    private suspend fun newer(address: HttpUrl, old: Tokens): Tokens? {
        val new = web(address).post<Refresh, Renewed>("auth/refresh", Refresh(old.refresh ?: return null))
        return Tokens(new.accessToken, new.refreshToken ?: old.refresh)
    }

    private fun web(address: HttpUrl, login: TokenLogin? = null) = Web(http, address.at(Api), login)

    private companion object {
        const val Api = "api/v1"

        /** A computer without a graphics card reads a page aloud in about a minute. */
        val SpeakingTakes = 5.minutes
    }
}
