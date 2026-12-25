package org.bookduet.history.hardcover

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.delay
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.bookduet.library.history.SignIn
import org.bookduet.library.history.Tokens
import org.bookduet.sources.FreeLibrary
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.Web

/** What Hardcover knows this app by. Empty while nobody has told it about this copy. */
fun interface HardcoverApp {
    fun id(): String
}

@ContributesBinding(AppScope::class)
@Inject
class RegisteredApp(private val context: Context) : HardcoverApp {
    override fun id() = context.getString(R.string.hardcover_app)
}

/**
 * As docs.hardcover.app/api/oauth describes it, read in December 2026: the way for a device. It asks apps never to let
 * a reader paste a key of their own, which can do everything.
 */
@Inject
class HardcoverSignIn(http: OkHttpClient, private val app: HardcoverApp) : SignIn {
    private val web = Web(http, "https://api.hardcover.app/oauth2".toHttpUrl())

    override val possible get() = app.id().isNotEmpty()

    override suspend fun begin(toRate: Boolean): SignIn.Code {
        val answer = ask("device", "client_id" to app.id(), "scope" to if (toRate) "$Reads $Writes" else Reads)
        val begun = web.read<Begun>(answer)
        return SignIn.Code(
            begun.code,
            begun.page,
            begun.full ?: begun.page,
            begun.secret,
            begun.seconds,
            begun.every ?: UsualWait
        )
    }

    override suspend fun finish(code: SignIn.Code): Tokens? {
        var every = code.everySeconds
        var waited = 0L
        while (waited < code.seconds) {
            delay(every * SecondMillis)
            waited += every
            val answer = try {
                ask("token", "grant_type" to DeviceGrant, "device_code" to code.secret, "client_id" to app.id())
            } catch (_: SourceProblem.Unreachable) {
                // The reader is in the browser, and the phone may lose its network meanwhile.
                continue
            }
            when (problemOf(answer)) {
                null -> return tokens(answer)
                "slow_down" -> every += UsualWait
                "expired_token" -> return null
                in No -> throw SourceProblem.WrongLogin()
                // The reader hasn't typed it yet, or the site is busy.
                else -> Unit
            }
        }
        return null
    }

    override suspend fun renew(renew: String): Tokens {
        val answer = ask("token", "grant_type" to "refresh_token", "refresh_token" to renew, "client_id" to app.id())
        return when (problemOf(answer)) {
            null -> tokens(answer)
            in No -> throw SourceProblem.WrongLogin()
            else -> throw SourceProblem.Broken("Answered ${answer.code}")
        }
    }

    override suspend fun leave(renew: String) {
        web.good(ask("revoke", "token" to renew, "token_type_hint" to "refresh_token", "client_id" to app.id()))
    }

    private suspend fun ask(path: String, vararg form: Pair<String, String>): Web.Answer {
        val body = FormBody.Builder().apply { form.forEach { (name, value) -> add(name, value) } }.build()
        return web.ask(web.address(path)) { header("User-Agent", FreeLibrary.AppName).post(body) }
    }

    /** Null for a good answer, and empty when it can't be read. */
    private fun problemOf(answer: Web.Answer): String? = if (answer.code == Good) null else try {
        Web.Json.decodeFromString<Refused>(answer.text).error
    } catch (_: SerializationException) {
        ""
    }

    private fun tokens(answer: Web.Answer) = web.read<Given>(answer).let { Tokens(it.token, it.renew, it.seconds) }

    @Serializable
    private class Begun(
        @SerialName("device_code") val secret: String,
        @SerialName("user_code") val code: String,
        @SerialName("verification_uri") val page: String,
        @SerialName("verification_uri_complete") val full: String? = null,
        @SerialName("expires_in") val seconds: Long,
        @SerialName("interval") val every: Long? = null
    )

    @Serializable
    private class Given(
        @SerialName("access_token") val token: String,
        @SerialName("refresh_token") val renew: String,
        @SerialName("expires_in") val seconds: Long
    )

    @Serializable
    private class Refused(val error: String = "")

    private companion object {
        /** The reader's name, their shelves, and the ratings of books for our server. */
        const val Reads = "read:me:content read:library read:catalog"
        const val Writes = "write:library"
        const val DeviceGrant = "urn:ietf:params:oauth:grant-type:device_code"

        /** That the reader or the site doesn't let the app in. Any other problem is the site's own, and passes. */
        val No = setOf("access_denied", "invalid_grant", "invalid_client", "unauthorized_client")
        const val Good = 200
        const val UsualWait = 5L
        const val SecondMillis = 1_000L
    }
}
