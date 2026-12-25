package org.bookduet.sources

import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.Interceptor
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
        if (answer.code != Refused || !login.renew(answer)) return answer
        answer.close()
        return chain.proceed(login.signed(asked))
    }

    private fun Login.signed(asked: Request): Request {
        val signed = sign(asked)
        return signed.keepFor(asked.url, signed.headers.names() - asked.headers.names())
    }

    private companion object {
        const val Refused = 401
    }
}

/** Marks [headers] as meant for the server at [address] alone. */
internal fun Request.keepFor(address: HttpUrl, headers: Set<String>): Request {
    val before = tag(Kept::class.java)?.headers.orEmpty()
    return newBuilder().tag(Kept::class.java, Kept(address, before + headers)).build()
}

internal class Kept(val address: HttpUrl, val headers: Set<String>)

/** A server may send a request on to another one, which must not see the login. */
object KeepSecrets : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val kept = request.tag(Kept::class.java) ?: return chain.proceed(request)
        val same = request.url.host == kept.address.host && request.url.port == kept.address.port &&
            request.url.scheme == kept.address.scheme
        if (same) return chain.proceed(request)
        return chain.proceed(request.newBuilder().apply { kept.headers.forEach(::removeHeader) }.build())
    }
}
