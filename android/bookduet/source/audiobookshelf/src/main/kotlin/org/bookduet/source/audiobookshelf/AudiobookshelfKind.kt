package org.bookduet.source.audiobookshelf

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.bookduet.sources.KeyLogin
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
import org.bookduet.store.Connected
import org.bookduet.store.Connections

@ContributesIntoSet(AppScope::class)
@Inject
class AudiobookshelfKind(
    private val http: OkHttpClient,
    private val connections: Connections,
    private val secrets: Secrets
) : SourceKind {
    override val id = "audiobookshelf"
    override val shown = SourceKind.Shown(
        R.string.audiobookshelf,
        R.string.audiobookshelf_about,
        Shared.drawable.source_headphones,
        place = 3
    )
    override val signIn = SourceKind.SignIn(
        ways = listOf(Way.Password, Way.Browser, Way.ApiKey),
        address = Shared.string.form_server,
        example = "home.example/audio",
        user = Shared.string.form_user,
        action = Shared.string.form_sign_in
    )

    override suspend fun connect(answers: Answers): Connection {
        val web = Web(http, answers.address.toHttpUrl())
        if (web.get<Status>("status").app != id) throw SourceProblem.OtherServer(null)
        val (user, kept) = when (answers.way) {
            Way.Password -> web.signIn(SignIn(answers.user.orEmpty(), answers.password.orEmpty()))
            Way.Browser -> OpenId(http, web).finish(answers.back ?: throw SourceProblem.WrongLogin())
            Way.ApiKey -> {
                val key = answers.apiKey.orEmpty()
                Web(http, web.base, KeyLogin.bearer(key)).get<Me>("api/me") to mapOf(ApiKey to key)
            }
        }
        return Connection(web.base.host, answers.address, user.username, secrets = kept)
    }

    private suspend fun Web.signIn(answers: SignIn): Pair<Me, Map<String, String>> {
        val body = Web.Json.encodeToString(answers)
        val user = read<SignedIn>(ask(address("login")) { post(body.asJson()).header("x-return-tokens", "true") }).user
        return user to user.tokens().asSecrets()
    }

    override suspend fun browse(answers: Answers): Browse = OpenId(http, Web(http, answers.address.toHttpUrl())).start()

    override suspend fun isAt(address: String): Boolean = try {
        Web(http, address.toHttpUrl()).get<Status>("status").app == id
    } catch (_: SourceProblem) {
        false
    }

    override fun open(connected: Connected, secrets: Map<String, String>): Audiobookshelf {
        val address = connected.address.orEmpty().toHttpUrl()
        val tokens = Tokens.of(secrets)
        val login = when {
            tokens == null -> KeyLogin.bearer(secrets[ApiKey].orEmpty())
            else -> TokenLogin(tokens, { newer(address, it) }, { this.secrets.add(connected.id, it.asSecrets()) })
        }
        return Audiobookshelf(Web(http, address, login), connected, connections)
    }

    private suspend fun newer(address: HttpUrl, old: Tokens): Tokens? {
        val web = Web(http, address)
        val refresh = old.refresh ?: return null
        return web.read<SignedIn>(
            web.ask(web.address("auth/refresh")) { post("{}".asJson()).header("x-refresh-token", refresh) }
        ).user.tokens()
    }

    private companion object {
        const val ApiKey = "apiKey"
    }
}
