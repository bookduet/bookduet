package org.bookduet.sources

import java.io.IOException
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import okhttp3.Response

/** What a server gives for a password: [access] is shown with each request, [refresh] once, for a new pair. */
data class Tokens(val access: String, val refresh: String?) {
    fun asSecrets(): Map<String, String> = listOfNotNull(Access to access, refresh?.let { Refresh to it }).toMap()

    companion object {
        private const val Access = "access"
        private const val Refresh = "refresh"

        fun of(secrets: Map<String, String>): Tokens? = secrets[Access]?.let { Tokens(it, secrets[Refresh]) }
    }
}

/**
 * A login that runs out. [newer] gets new [Tokens] for the old ones, or null when the reader has to sign in again;
 * [keep] must have them before they are used: the old ones are no good any more.
 */
class TokenLogin(
    private var tokens: Tokens,
    private val newer: suspend (Tokens) -> Tokens?,
    private val keep: suspend (Tokens) -> Unit = {}
) : Login {
    @Synchronized
    override fun sign(request: Request): Request = KeyLogin.bearer(tokens.access).sign(request)

    @Synchronized
    override fun renew(refused: Response): Boolean {
        // Another request was refused too, and has renewed them already.
        if (refused.request.header("Authorization") != "Bearer ${tokens.access}") return true
        return runBlocking(InRequest) {
            val new = try {
                newer(tokens)
            } catch (_: SourceProblem.WrongLogin) {
                null
            } catch (problem: SourceProblem) {
                // That says nothing about the login: it may be good again in a moment.
                throw IOException("Can't be renewed now", problem)
            } ?: return@runBlocking false
            keep(new)
            tokens = new
            true
        }
    }
}

/** Adds [new] to what is kept for [source]. */
suspend fun Secrets.add(source: String, new: Map<String, String>) = keep(source, of(source) + new)
