package org.bookduet.source.calibre

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.bookduet.sources.ChallengedLogin
import org.bookduet.sources.R as Shared
import org.bookduet.sources.SourceKind
import org.bookduet.sources.SourceKind.Answers
import org.bookduet.sources.SourceKind.Connection
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.Web
import org.bookduet.store.Connected
import org.bookduet.store.Connections

/** Calibre's content server. */
@ContributesIntoSet(AppScope::class)
@Inject
class CalibreKind(private val http: OkHttpClient, private val connections: Connections) : SourceKind {
    override val id = "calibre"
    override val shown =
        SourceKind.Shown(R.string.calibre, R.string.calibre_about, Shared.drawable.source_library, place = 2)
    override val signIn = SourceKind.SignIn(
        address = Shared.string.form_server,
        example = "http://192.168.1.20:8080",
        user = Shared.string.form_user,
        optional = true,
        action = Shared.string.form_connect,
        note = R.string.calibre_note
    )

    override suspend fun connect(answers: Answers): Connection {
        val address = answers.address.toHttpUrl()
        web(address, answers.user, answers.password).get<LibraryInfo>(LibraryInfo.Path)
        val password = answers.password?.ifEmpty { null }
        val secrets = password?.let { mapOf(Password to it) }.orEmpty()
        return Connection(address.host, answers.address, answers.user?.ifEmpty { null }, secrets = secrets)
    }

    override suspend fun isAt(address: String): Boolean = try {
        // It names itself on every answer, also on one that asks for a login.
        val answer = Web(http, address.toHttpUrl()).ask("GET", LibraryInfo.Path)
        answer.headers["Server"].orEmpty().startsWith("calibre") || "library_map" in answer.text ||
            "realm=\"calibre\"" in answer.headers["WWW-Authenticate"].orEmpty()
    } catch (_: SourceProblem) {
        false
    }

    override fun open(connected: Connected, secrets: Map<String, String>): Calibre {
        val address = connected.address.orEmpty().toHttpUrl()
        return Calibre(web(address, connected.user, secrets[Password]), connected, connections)
    }

    private fun web(address: HttpUrl, user: String?, password: String?) =
        Web(http, address, user?.ifEmpty { null }?.let { ChallengedLogin(it, password.orEmpty()) })

    private companion object {
        const val Password = "password"
    }
}
