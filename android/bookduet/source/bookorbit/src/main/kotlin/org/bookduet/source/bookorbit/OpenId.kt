package org.bookduet.source.bookorbit

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.bookduet.sources.Proof
import org.bookduet.sources.SourceKind.Back
import org.bookduet.sources.SourceKind.Browse
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.Web

/** Signing in at the reader's own OpenID provider, the first one the server has. */
internal class OpenId(private val web: Web) {

    suspend fun start(): Browse {
        val provider = web.get<LoginOptions>("auth/login-options").oidcProviders.find { it.enabled }
            ?: throw SourceProblem.NoPage()
        val started = web.read<OidcState>(web.ask("POST", "auth/oidc/${provider.slug}/state"))
        val proof = Proof()
        val nonce = Proof.random()
        val page = started.authorizationEndpoint.toHttpUrlOrNull()?.newBuilder() ?: throw SourceProblem.NoPage()
        mapOf(
            "response_type" to "code",
            "client_id" to provider.clientId,
            "redirect_uri" to Address,
            "scope" to provider.scopes,
            "state" to started.state,
            "nonce" to nonce,
            "code_challenge" to proof.challenge,
            "code_challenge_method" to "S256"
        ).forEach { (name, value) -> page.addQueryParameter(name, value) }
        return Browse("${page.build()}", mapOf(Verifier to proof.verifier, State to started.state, Nonce to nonce))
    }

    suspend fun finish(back: Back): SignedIn {
        val state = back.kept[State].orEmpty()
        val code = back.said("code")
        if (code == null || back.said("state") != state) throw SourceProblem.WrongLogin()
        return web.post(
            "auth/oidc/callback",
            OidcBack(code, back.kept[Verifier].orEmpty(), Address, back.kept[Nonce].orEmpty(), state)
        )
    }

    private companion object {
        /** The only one the server allows an app, unless its owner says otherwise. */
        const val Address = "bookorbit://oauth2-callback"
        const val Verifier = "verifier"
        const val State = "state"
        const val Nonce = "nonce"
    }
}
