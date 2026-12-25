package org.bookduet.sources

import java.security.MessageDigest
import java.security.SecureRandom
import okhttp3.Challenge
import okhttp3.Request
import okhttp3.Response

/** A user and a password, sent the way the server asks for them: digest, or basic. */
class ChallengedLogin(private val user: String, private val password: String) : Login {
    private var challenge: Challenge? = null
    private var asked = 0

    @Synchronized
    override fun sign(request: Request): Request {
        val answer = challenge?.let { if (it.isDigest()) digest(it, request) else null }
        return when {
            answer != null -> request.newBuilder().headers(
                // A user's name may have any letters.
                request.headers.newBuilder().removeAll(
                    "Authorization"
                ).addUnsafeNonAscii("Authorization", answer).build()
            ).build()
            challenge != null -> KeyLogin.basic(user, password).sign(request)
            else -> request
        }
    }

    @Synchronized
    override fun renew(refused: Response): Boolean {
        val sent = refused.request.header("Authorization")
        val now = refused.challenges().run { find { it.isDigest() } ?: find { it.scheme.equals("basic", true) } }
        val before = challenge?.nonce
        challenge = now ?: return false
        asked = 0
        return when {
            sent == null -> true
            // Another request may have renewed it since this one was sent.
            before != null && "nonce=\"$before\"" !in sent -> true
            else -> now.authParams["stale"].equals("true", ignoreCase = true)
        }
    }

    private fun Challenge.isDigest() = scheme.equals("digest", ignoreCase = true)

    private val Challenge.nonce get() = authParams["nonce"]

    private fun digest(asks: Challenge, request: Request): String {
        val realm = asks.authParams["realm"].orEmpty()
        val nonce = asks.nonce.orEmpty()
        val algorithm = asks.authParams["algorithm"]
        val uri = request.url.encodedPath + request.url.encodedQuery?.let { "?$it" }.orEmpty()
        val sha = algorithm?.uppercase()?.startsWith("SHA-256") == true
        fun hash(text: String) =
            MessageDigest.getInstance(if (sha) "SHA-256" else "MD5").digest(text.toByteArray()).toHexString()

        val count = "%08x".format(++asked)
        val own = ByteArray(OwnBytes).also(SecureRandom()::nextBytes).toHexString()
        val who = hash("$user:$realm:$password").let {
            if (algorithm?.endsWith("-sess", ignoreCase = true) == true) hash("$it:$nonce:$own") else it
        }
        val what = hash("${request.method}:$uri")
        val quality = asks.authParams["qop"]?.split(',')?.map { it.trim() }?.find { it == "auth" }
        val answer = if (quality == null) hash("$who:$nonce:$what") else hash("$who:$nonce:$count:$own:$quality:$what")
        return buildString {
            append("""Digest username="${quoted(user)}", realm="${quoted(realm)}", nonce="$nonce", uri="$uri", """)
            append("""response="$answer"""")
            algorithm?.let { append(", algorithm=$it") }
            asks.authParams["opaque"]?.let { append(""", opaque="$it"""") }
            quality?.let { append(""", qop=$it, nc=$count, cnonce="$own"""") }
        }
    }

    private fun quoted(text: String) = text.replace("\\", "\\\\").replace("\"", "\\\"")

    private companion object {
        const val OwnBytes = 8
    }
}
