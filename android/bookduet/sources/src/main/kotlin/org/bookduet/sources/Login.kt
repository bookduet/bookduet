package org.bookduet.sources

import java.io.IOException
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/** What a server wants to see with each request. [Signing] adds it, so that no one else has to know it. */
interface Login {
    fun sign(request: Request): Request

    /** [refused] says the login isn't good any more. Whether it is worth asking again. */
    fun renew(refused: Response): Boolean = false
}

internal object NoLogin : Login {
    override fun sign(request: Request) = request
}

/** A login that is one header, always the same. */
class KeyLogin(private val header: String, private val value: String) : Login {
    override fun sign(request: Request) = request.newBuilder().header(header, value).build()

    companion object {
        fun basic(user: String, password: String) =
            KeyLogin("Authorization", Credentials.basic(user, password, Charsets.UTF_8))

        fun bearer(key: String) = KeyLogin("Authorization", "Bearer $key")
    }
}

/**
 * Signs what is asked with the login it is tagged with, or the one [find] knows for its address: a cover and a stream
 * are signed too, and a login that ran out is renewed in the middle of a book.
 */
class Signing(private val find: (HttpUrl) -> Login? = { null }) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val asked = chain.request()
        val login = asked.tag(Login::class.java) ?: find(asked.url) ?: return chain.proceed(asked)
        val answer = chain.proceed(login.signed(asked))
        if (answer.code != Refused || !answer.closedOnFailure { login.renew(answer) }) return answer
        answer.close()
        return chain.proceed(login.signed(asked))
    }

    private fun Login.signed(asked: Request): Request = try {
        sign(asked)
    } catch (problem: IllegalArgumentException) {
        // A key with letters that no header can hold. Only an IOException is expected here.
        throw IOException("Can't be sent", problem)
    }

    private inline fun Response.closedOnFailure(work: () -> Boolean): Boolean = try {
        work()
    } catch (problem: IOException) {
        close()
        throw problem
    }

    private companion object {
        const val Refused = 401
    }
}

/**
 * A server may send a request on to another one, which must see neither the login nor anything else that was meant for
 * the first. To be added after everything that changes the request.
 */
fun OkHttpClient.Builder.keepSecrets(): OkHttpClient.Builder = addInterceptor { chain ->
    val request = chain.request()
    chain.proceed(request.newBuilder().tag(Meant::class.java, Meant(request)).build())
}.addNetworkInterceptor { chain ->
    val request = chain.request()
    val meant = request.tag(Meant::class.java)
    when {
        meant == null || request.url.isWith(meant.address) -> chain.proceed(request)
        // A password, a token or a note, sent again as it is.
        request.body != null -> throw IOException("Sent on to another server")
        else -> chain.proceed(request.newBuilder().apply { meant.secret.forEach(::removeHeader) }.build())
    }
}

private class Meant(request: Request) {
    val address = request.url

    /** All that the app put there itself. */
    val secret = request.headers.names().filterNot { it.lowercase() in Harmless }

    private companion object {
        val Harmless = setOf("accept", "range", "if-range", "user-agent")
    }
}
