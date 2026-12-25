package org.bookduet.source.opds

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
import org.bookduet.sources.at
import org.bookduet.store.Connected
import org.bookduet.store.Connections

/** Any catalogue in the OPDS format. */
@ContributesIntoSet(AppScope::class)
@Inject
class OpdsKind(private val http: OkHttpClient, private val connections: Connections) : SourceKind {
    override val id = "opds"
    override val shown = SourceKind.Shown(R.string.opds, R.string.opds_about, Shared.drawable.source_globe, place = 6)
    override val signIn = SourceKind.SignIn(
        address = R.string.opds_address,
        example = "https://home.example/opds",
        askName = true,
        user = Shared.string.form_user,
        optional = true,
        action = Shared.string.form_connect,
        note = R.string.opds_note,
        noteAtHome = R.string.opds_at_home
    )
    override val scattered = true

    override suspend fun connect(answers: Answers): Connection {
        val typed = answers.address.toHttpUrl()
        val user = answers.user?.ifEmpty { null }
        val (address, title) = find(typed, user, answers.password)
        val secrets = listOfNotNull(
            answers.password?.ifEmpty { null }?.let { Password to it },
            // Some have a key there.
            address.query?.let { Query to it }
        )
        val name = title.trim().ifEmpty { address.host }
        return Connection(name, "${address.newBuilder().query(null).build()}", user, secrets = secrets.toMap())
    }

    /** Where the catalogue begins: at [typed], or where most servers have theirs. */
    private suspend fun find(typed: HttpUrl, user: String?, password: String?): Pair<HttpUrl, String> {
        val problem = try {
            return typed to source(typed, user, password).feed(typed).title
        } catch (other: SourceProblem.OtherServer) {
            other
        } catch (none: SourceProblem.NotFound) {
            none
        }
        val usual = typed.at("opds")
        try {
            return usual to source(usual, user, password).feed(usual).title
        } catch (login: SourceProblem.WrongLogin) {
            throw login
        } catch (_: SourceProblem) {
            throw problem
        }
    }

    override suspend fun isAt(address: String): Boolean = try {
        source(address.toHttpUrl(), null, null).feed(address.toHttpUrl())
        true
    } catch (_: SourceProblem.WrongLogin) {
        // It shows nothing before the login; only its address tells.
        address.toHttpUrl().pathSegments.any { it.equals("opds", ignoreCase = true) }
    } catch (_: SourceProblem) {
        false
    }

    override fun open(connected: Connected, secrets: Map<String, String>): Opds {
        val address = connected.address.orEmpty().toHttpUrl().newBuilder().query(secrets[Query]).build()
        return source(address, connected.user, secrets[Password], connected)
    }

    private fun source(address: HttpUrl, user: String?, password: String?, connected: Connected? = null) = Opds(
        Web(http, address, user?.let { ChallengedLogin(it, password.orEmpty()) }),
        connected ?: Connected(id, id, "", "$address", user, addedAt = 0),
        connections
    )

    private companion object {
        const val Password = "password"
        const val Query = "query"
    }
}
