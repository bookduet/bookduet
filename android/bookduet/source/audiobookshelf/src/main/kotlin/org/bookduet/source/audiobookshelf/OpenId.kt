package org.bookduet.source.audiobookshelf

import okhttp3.OkHttpClient
import org.bookduet.sources.Proof
import org.bookduet.sources.SourceKind.Back
import org.bookduet.sources.SourceKind.Browse
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.Web

/**
 * Signing in at the reader's own OpenID provider. The server stands in between: it remembers the app by a cookie, and
 * sends the reader back to the app only if its list of addresses has the app's.
 */
internal class OpenId(http: OkHttpClient, private val web: Web) {
    private val still = Web(http.newBuilder().followRedirects(false).build(), web.base)

    suspend fun start(): Browse {
        val proof = Proof()
        val state = Proof.random()
        val answer = Addresses.firstNotNullOfOrNull { address ->
            still.ask(
                "GET",
                "auth/openid",
                null,
                "response_type" to "code",
                "code_challenge" to proof.challenge,
                "code_challenge_method" to "S256",
                "redirect_uri" to address,
                "client_id" to "BookDuet",
                "state" to state
            ).takeIf { it.code in Elsewhere }
        } ?: throw SourceProblem.NoPage()
        val page = answer.headers["Location"] ?: throw SourceProblem.NoPage()
        val cookies = answer.headers.values("Set-Cookie").joinToString("; ") { it.substringBefore(';') }
        return Browse(page, mapOf(Verifier to proof.verifier, State to state, Cookies to cookies))
    }

    suspend fun finish(back: Back): Pair<Me, Map<String, String>> {
        val code = back.said("code")
        if (code == null || back.said("state") != back.kept[State]) throw SourceProblem.WrongLogin()
        val callback = web.address(
            "auth/openid/callback",
            "state" to back.kept[State],
            "code" to code,
            "code_verifier" to back.kept[Verifier]
        )
        val answer = web.ask(callback) {
            header("Cookie", back.kept[Cookies].orEmpty())
            header("x-return-tokens", "true")
        }
        val user = web.read<SignedIn>(answer).user
        return user to user.tokens().asSecrets()
    }

    private companion object {
        /** Ours, if the server's owner has added it, and the one every server allows. */
        val Addresses = listOf("bookduet://oauth", "audiobookshelf://oauth")
        val Elsewhere = 300..399
        const val Verifier = "verifier"
        const val State = "state"
        const val Cookies = "cookies"
    }
}
